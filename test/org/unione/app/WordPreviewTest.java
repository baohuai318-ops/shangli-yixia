package org.unione.app;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.zip.*;

public final class WordPreviewTest {
    static void p16(byte[] b,int o,int v){b[o]=(byte)v;b[o+1]=(byte)(v>>8);}
    static void p32(byte[] b,int o,int v){for(int k=0;k<4;k++)b[o+k]=(byte)(v>>(8*k));}
    static void dir(byte[] b,int off,String name,int type,int sector,int size){
        byte[] n=(name+"\0").getBytes(StandardCharsets.UTF_16LE);
        System.arraycopy(n,0,b,off,n.length);p16(b,off+64,n.length);b[off+66]=(byte)type;p32(b,off+68,-1);p32(b,off+72,-1);p32(b,off+76,-1);p32(b,off+116,sector);p32(b,off+120,size);
    }
    static byte[] fixtureDoc(boolean ansi){
        int block=512;byte[] b=new byte[19*block];
        byte[] magic={(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1};
        System.arraycopy(magic,0,b,0,8);p16(b,26,3);p16(b,28,0xfffe);p16(b,30,9);p16(b,32,6);
        p32(b,44,1);p32(b,48,16);p32(b,56,4096);p32(b,60,-2);p32(b,64,0);p32(b,68,-2);p32(b,72,0);
        for(int i=0;i<109;i++)p32(b,76+4*i,-1);p32(b,76,17);
        int word=block,table=9*block,dir=17*block,fat=18*block;
        p16(b,word,0xa5ec);p16(b,word+2,0xc1);p16(b,word+10,0x200);p16(b,word+32,14);p16(b,word+62,22);
        String text=ansi?"Hello\rWorld":"校园作业\r数学分析";
        p32(b,word+76,text.length());p16(b,word+152,34);p32(b,word+418,0);p32(b,word+422,21);
        byte[] chars=text.getBytes(ansi?StandardCharsets.ISO_8859_1:StandardCharsets.UTF_16LE);
        System.arraycopy(chars,0,b,word+1024,chars.length);
        b[table]=2;p32(b,table+1,16);p32(b,table+5,0);p32(b,table+9,text.length());p32(b,table+15,ansi?0x40000800:1024);
        dir(b,dir,"Root Entry",5,-2,0);dir(b,dir+128,"1Table",2,0,4096);dir(b,dir+256,"WordDocument",2,0,4096);dir(b,dir+384,"1Table",2,8,4096);p32(b,dir+76,2);p32(b,dir+256+72,3);
        for(int i=0;i<128;i++)p32(b,fat+4*i,-1);
        for(int i=0;i<16;i++)p32(b,fat+4*i,i==7||i==15?-2:i+1);p32(b,fat+64,-2);p32(b,fat+68,-3);
        return b;
    }
    static void writeDocx(Path path,String xml)throws Exception{
        try(ZipOutputStream z=new ZipOutputStream(Files.newOutputStream(path))){
            z.putNextEntry(new ZipEntry("word/document.xml"));z.write(xml.getBytes(StandardCharsets.UTF_8));z.closeEntry();
        }
    }
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        Path docx=Files.createTempFile("word-preview-test",".docx"),doc=Files.createTempFile("word-preview-test",".doc");
        try{
            writeDocx(docx,"<w:document xmlns:w='http://schemas.openxmlformats.org/wordprocessingml/2006/main'><w:body><w:p><w:r><w:t>数学分析</w:t><w:br/><w:t>作业</w:t></w:r></w:p><w:tbl><w:tr><w:tc><w:p><w:r><w:t>甲</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>乙</w:t></w:r></w:p></w:tc></w:tr></w:tbl></w:body></w:document>");
            String text=WordPreview.read(docx.toFile()).text();check(text.contains("数学分析\n作业"));check(text.contains("甲")&&text.contains("|")&&text.contains("乙"));
            Files.write(doc,fixtureDoc(false));check(WordPreview.read(doc.toFile()).text().equals("校园作业\n数学分析"));
            Files.write(doc,fixtureDoc(true));check(WordPreview.read(doc.toFile()).text().equals("Hello\nWorld"));
            writeDocx(docx,"<!DOCTYPE x [<!ENTITY external SYSTEM 'file:///not-readable'>]><x>&external;</x>");
            boolean rejected=false;try{WordPreview.read(docx.toFile());}catch(Exception e){rejected=true;}check(rejected);
            byte[] broken=fixtureDoc(false);p32(broken,18*512,0);Files.write(doc,broken);
            rejected=false;try{WordPreview.read(doc.toFile());}catch(Exception e){rejected=true;}check(rejected);
            System.out.println("WordPreviewTest: DOCX structure, binary DOC Unicode + ANSI, hostile XML and cyclic container PASS");
        }finally{Files.deleteIfExists(docx);Files.deleteIfExists(doc);}
    }
}
