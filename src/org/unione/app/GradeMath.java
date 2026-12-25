package org.unione.app;
final class GradeMath {
    static double points(int n){
        if(n<0||n>100)throw new IllegalArgumentException();
        return n<60?0:n==60?1:n<70?1.5:n<75?2:n<80?2.5:n<85?3:n<90?3.5:n<95?4:4.5;
    }
    double sum,weight;
    void add(double credits,double grade){
        if(Double.isFinite(credits)&&credits>0&&grade>=0&&grade<=4.5){sum+=credits*grade;weight+=credits;}
    }
    String mean(){return weight>0?String.format(java.util.Locale.ROOT,"%.2f",sum/weight):"—";}
}