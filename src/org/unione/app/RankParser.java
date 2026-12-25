package org.unione.app;

import java.text.Normalizer;
import java.util.regex.*;

/** Extracts only explicit rank and cohort size from the official personal certificate text. */
final class RankParser {
    record Rank(int rank,int total) {}
    private RankParser(){}
    private static final Pattern STATEMENT=Pattern.compile("该生在该专业现排名为第([0-9]{1,6})名(?:[,，;；。])?该专业共有学生([0-9]{1,6})名");
    static Rank extract(String text){
        if(text==null||text.length()>250000)return null;
        String t=Normalizer.normalize(text,Normalizer.Form.NFKC).replaceAll("[\\s\\p{Z}\\u200b\\ufeff]+","");
        if(!t.contains("专业排名证明"))return null;
        Matcher m=STATEMENT.matcher(t);Rank result=null;
        while(m.find()){
            try{
                int rank=Integer.parseInt(m.group(1)),total=Integer.parseInt(m.group(2));
                if(rank<=0||total<=0||rank>total||total>100000)return null;
                Rank next=new Rank(rank,total);
                if(result!=null&&!result.equals(next))return null;
                result=next;
            }catch(NumberFormatException ignored){return null;}
        }
        return result;
    }
}
