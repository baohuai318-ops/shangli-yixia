package org.unione.app;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Bounded, offline, read-only text preview for OOXML and Word 97-2003.
 * Does not execute macros, resolve external resources or attempt exact print layout. */
final class WordPreview {
    private static final int MAX_FILE=25*1024*1024, MAX_XML=8*1024*1024, MAX_CHARS=120000;
    record Result(String text,boolean truncated){}
    static Result read(File file) throws Exception {
        if(file.length()<8||file.length()>MAX_FILE)throw new IOException("Unsupported file size");
        try(InputStream in=new FileInputStream(file)){
            byte[] head=in.readNBytes(8);
            if(head[0]==0x50&&head[1]==0x4b)return docx(file);
            if(Arrays.equals(head,new byte[]{(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1}))return doc(file);
        }
        throw new IOException("Not a supported Word document");
    }
    private static byte[] bounded(InputStream in,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
        while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||out.size()>max-n)throw new IOException("Preview too large");out.write(b,0,n);}
        return out.toByteArray();
    }
    private static Result docx(File file)throws Exception{
        byte[] xml;
        try(ZipFile zip=new ZipFile(file)){
            ZipEntry entry=zip.getEntry("word/document.xml");
            if(entry==null||entry.getSize()>MAX_XML)throw new IOException("No document body");
            try(InputStream in=zip.getInputStream(entry)){xml=bounded(in,MAX_XML);}
        }
        // XML may be UTF-8 or Unicode; forbid declarations/entities before invoking parser.
        String scan=new String(xml,StandardCharsets.ISO_8859_1).replace(String.valueOf((char)0),"").toLowerCase(Locale.ROOT);
        if(scan.contains("<!doctype")||scan.contains("<!entity"))throw new IOException("External XML declarations not permitted");
        SAXParserFactory f=SAXParserFactory.newInstance();f.setNamespaceAware(true);
        XMLReader r=f.newSAXParser().getXMLReader();
        try{r.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(SAXException ignored){}
        try{r.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(SAXException ignored){}
        r.setEntityResolver((p,s)->{throw new SAXException("External entity");});
        StringBuilder out=new StringBuilder();boolean[] clipped={false};
        r.setContentHandler(new DefaultHandler(){
            boolean text=false;int cells=0,rows=0,body=0,depth=0;
            void append(String s){if(out.length()>=MAX_CHARS){clipped[0]=true;return;}int remaining=MAX_CHARS-out.length();out.append(s,0,Math.min(remaining,s.length()));if(s.length()>remaining)clipped[0]=true;}
            boolean word(String ns){return ns.equals("http://schemas.openxmlformats.org/wordprocessingml/2006/main")||ns.equals("http://purl.oclc.org/ooxml/wordprocessingml/main");}
            @Override public void startElement(String ns,String local,String q,Attributes a)throws SAXException{
                if(++depth>128||Thread.currentThread().isInterrupted())throw new SAXException("Document too complex");if(!word(ns))return;
                if(local.equals("body"))body++;
                if(body==0)return;
                switch(local){case "t"->text=true;case "tab"->append("    ");case "br","cr"->append("\n");case "tr"->{rows++;cells=0;}case "tc"->{if(cells++>0)append("  |  ");}}
            }
            @Override public void characters(char[] c,int off,int len){if(text&&body>0)append(new String(c,off,len));}
            @Override public void endElement(String ns,String local,String q){
                depth--;if(!word(ns)||body==0)return;
                switch(local){case "t"->text=false;case "p"->{if(rows==0)append("\n");else append(" ");}case "tr"->{rows=Math.max(0,rows-1);append("\n");}case "body"->body--;}
            }
        });
        r.parse(new InputSource(new ByteArrayInputStream(xml)));
        return finish(out,clipped[0]);
    }
    private static Result finish(StringBuilder b,boolean clipped)throws IOException{
        String text=b.toString().strip();if(text.isEmpty())throw new IOException("No readable text");
        return new Result(text,clipped);
    }
    private static int i32(byte[] a,int off)throws IOException{
        if(off<0||off>a.length-4)throw new IOException("Invalid offset");
        return (a[off]&255)|((a[off+1]&255)<<8)|((a[off+2]&255)<<16)|(a[off+3]<<24);
    }
    private static int u16(byte[] a,int off)throws IOException{
        if(off<0||off>a.length-2)throw new IOException("Invalid offset");return (a[off]&255)|((a[off+1]&255)<<8);
    }
    private static int positive(int i)throws IOException{if(i<0)throw new IOException("Invalid count");return i;}
    private static final class Compound {
        final byte[] data; final int sector, count; final int[] fat, miniFat;
        final Map<String,Dir> entries=new HashMap<>();final byte[] miniStream;
        record Dir(int type,int first,int size){}
        Compound(byte[] data)throws IOException{
            this.data=data;if(data.length<512||u16(data,28)!=0xfffe||u16(data,32)!=6)throw new IOException("Invalid Word container");
            int shift=u16(data,30);if(shift!=9&&shift!=12)throw new IOException("Unknown sector size");sector=1<<shift;
            if(data.length<sector||data.length%sector!=0)throw new IOException("Incomplete container");
            count=data.length/sector-1;int numFat=positive(i32(data,44)),firstDir=i32(data,48),firstMini=i32(data,60),numMini=positive(i32(data,64)),firstDif=i32(data,68),numDif=positive(i32(data,72));
            if(numFat>count||numMini>count||numDif>count||i32(data,56)!=4096)throw new IOException("Invalid allocation tables");
            List<Integer> sectors=new ArrayList<>();for(int j=0;j<109&&sectors.size()<numFat;j++){int n=i32(data,76+4*j);if(n>=0){check(n);sectors.add(n);}}
            Set<Integer> visited=new HashSet<>();int dif=firstDif;
            for(int j=0;j<numDif&&sectors.size()<numFat;j++){check(dif);if(!visited.add(dif))throw new IOException("Circular directory");int off=offset(dif);for(int k=0;k<sector/4-1&&sectors.size()<numFat;k++){int n=i32(data,off+4*k);if(n>=0){check(n);sectors.add(n);}}dif=i32(data,off+sector-4);}
            if(sectors.size()!=numFat||new HashSet<>(sectors).size()!=numFat)throw new IOException("Incomplete allocation table");
            fat=new int[Math.min(count,numFat*(sector/4))];int index=0;
            for(int n:sectors)for(int k=0;k<sector/4&&index<fat.length;k++)fat[index++]=i32(data,offset(n)+4*k);
            if(fat.length<count)throw new IOException("Incomplete allocation table");
            byte[] directory=chain(firstDir,-1,fat,data,sector,true,MAX_FILE);
            // CFB streams are scoped by their owning storage. Embedded OLE objects may have
            // their own WordDocument/1Table names; only the root's direct child tree is ours.
            if(directory.length<128||(directory[66]&255)!=5)throw new IOException("Missing root");
            Dir root=entry(directory,0);
            ArrayDeque<Integer> pending=new ArrayDeque<>();BitSet directorySeen=new BitSet();
            pending.add(i32(directory,76));
            while(!pending.isEmpty()){
                int id=pending.removeFirst();if(id==-1)continue;
                if(id<=0||id>=directory.length/128||directorySeen.get(id))throw new IOException("Invalid directory tree");
                directorySeen.set(id);int off=id*128;
                int type=directory[off+66]&255;
                if(type!=1&&type!=2)throw new IOException("Invalid root child");
                pending.add(i32(directory,off+68));pending.add(i32(directory,off+72));
                // Do not follow child pointers of storage nodes.
                if(type!=2)continue;
                int bytes=u16(directory,off+64);
                if(bytes<2||bytes>64||bytes%2!=0)throw new IOException("Invalid stream name");
                String name=new String(directory,off,bytes-2,StandardCharsets.UTF_16LE);
                if(!name.equals("WordDocument")&&!name.equals("0Table")&&!name.equals("1Table"))continue;
                if(entries.putIfAbsent(name,entry(directory,off))!=null)throw new IOException("Duplicate root stream");
            }
            miniStream=root.size==0?new byte[0]:chain(root.first,root.size,fat,data,sector,true,MAX_FILE);
            byte[] ms=numMini==0?new byte[0]:chain(firstMini,numMini*sector,fat,data,sector,true,MAX_FILE);
            miniFat=new int[ms.length/4];for(int n=0;n<miniFat.length;n++)miniFat[n]=i32(ms,n*4);
        }
        static Dir entry(byte[] directory,int off)throws IOException{
            int size=i32(directory,off+120),hi=i32(directory,off+124);
            if(size<0||hi!=0||size>MAX_FILE)throw new IOException("Invalid stream size");
            return new Dir(directory[off+66]&255,i32(directory,off+116),size);
        }
        int offset(int s)throws IOException{check(s);return (s+1)*sector;}
        void check(int s)throws IOException{if(s<0||s>=count)throw new IOException("Invalid sector");}
        byte[] stream(String name)throws IOException{
            Dir d=entries.get(name);if(d==null)throw new IOException("Missing Word stream");
            if(d.size==0)return new byte[0];
            return d.size<4096?chain(d.first,d.size,miniFat,miniStream,64,false,MAX_FILE):chain(d.first,d.size,fat,data,sector,true,MAX_FILE);
        }
        static byte[] chain(int start,int length,int[] table,byte[] storage,int block,boolean header,int max)throws IOException{
            if(length>max)throw new IOException("Stream too large");ByteArrayOutputStream out=new ByteArrayOutputStream();BitSet seen=new BitSet();int n=start;
            while(n!=-2){
                if(n<0||n>=table.length||seen.get(n))throw new IOException("Invalid chain");seen.set(n);
                long off=((long)n+(header?1:0))*block;int take=length<0?block:Math.min(block,length-out.size());
                if(off<0||off+take>storage.length||out.size()>max-take)throw new IOException("Invalid stream");
                out.write(storage,(int)off,take);if(length>=0&&out.size()==length)return out.toByteArray();
                n=table[n];
            }
            if(length>=0&&out.size()!=length)throw new IOException("Incomplete stream");return out.toByteArray();
        }
    }
    private static Result doc(File file)throws IOException{
        Compound c=new Compound(Files.readAllBytes(file.toPath()));byte[] word=c.stream("WordDocument");
        if(word.length<154||u16(word,0)!=0xa5ec||u16(word,2)<0xc1)throw new IOException("Word 97-2003 only");
        int flags=u16(word,10);if((flags&0x8100)!=0)throw new IOException("Encrypted Word file");
        byte[] table=c.stream((flags&0x200)!=0?"1Table":"0Table");
        int pos=32;int csw=u16(word,pos);pos+=2+2*csw;int cslw=u16(word,pos);pos+=2;
        if(cslw<4)throw new IOException("Missing character count");int ccpText=positive(i32(word,pos+12));pos+=4*cslw;
        int pairs=u16(word,pos);pos+=2;if(pairs<=33)throw new IOException("Missing piece table");
        int clx=positive(i32(word,pos+33*8)),size=positive(i32(word,pos+33*8+4));
        if(clx>table.length-size||size<5)throw new IOException("Invalid piece table");
        int end=clx+size;pos=clx;
        while(pos<end&&table[pos]==1){int skip=u16(table,pos+1);pos+=3+skip;}
        if(pos>end-5||table[pos]!=2)throw new IOException("Missing text pieces");
        int len=positive(i32(table,pos+1));pos+=5;
        if(len<4||len>end-pos||(len-4)%12!=0)throw new IOException("Malformed piece table");
        int n=(len-4)/12,pcd=pos+4*(n+1);StringBuilder out=new StringBuilder();boolean clipped=false;
        for(int j=0;j<n;j++){
            int a=positive(i32(table,pos+j*4)),b=positive(i32(table,pos+(j+1)*4));if(b<a)throw new IOException("Invalid piece range");
            if(a>=ccpText)break;int chars=Math.min(b,ccpText)-a;if(chars==0)continue;
            int fc=i32(table,pcd+j*8+2);boolean comp=(fc&0x40000000)!=0;int off=fc&0x3fffffff;if(comp)off/=2;
            long byteCount=(long)chars*(comp?1:2);if(off<0||byteCount>word.length-off)throw new IOException("Invalid text offset");
            int remain=MAX_CHARS-out.length();if(remain<chars){chars=remain;clipped=true;}
            if(chars>0){String text=new String(word,off,chars*(comp?1:2),comp?Charset.forName("windows-1252"):StandardCharsets.UTF_16LE);
                for(int k=0;k<text.length();k++){char x=text.charAt(k);if(x==13||x==11||x==12)out.append('\n');else if(x==7)out.append("  |  ");else if(x==9)out.append("    ");else if(x>=32&&x!=0xfffc)out.append(x);if(out.length()>=MAX_CHARS){clipped=true;break;}}
            }
            if(clipped)break;
        }
        return finish(out,clipped);
    }
}
