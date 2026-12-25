package org.unione.app;
public final class RankParserTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        String title="专业排名证明\n";
        check(RankParser.extract(title+"该生在该专业现排名为第 18 名，\n该专业共有学生 72 名").equals(new RankParser.Rank(18,72)));
        check(RankParser.extract(title+"该生在该专业现排名为第１２名， 该专业共有学生４１名").equals(new RankParser.Rank(12,41)));
        check(RankParser.extract("该生在该专业现排名为第18名，该专业共有学生72名")==null);
        check(RankParser.extract(title+"绩点为3.6 课程排名第1名/80")==null);
        check(RankParser.extract(title+"该生在该专业现排名为第73名，该专业共有学生72名")==null);
        check(RankParser.extract(title+"该生在该专业现排名为第0名，该专业共有学生72名")==null);
        check(RankParser.extract(title+"该生在该专业现排名为第3名，该专业共有学生72名。该生在该专业现排名为第4名，该专业共有学生72名")==null);
        System.out.println("RankParserTest PASS: official wording, whitespace/fullwidth, rank bounds, conflicting or non-certificate data rejected");
    }
}
