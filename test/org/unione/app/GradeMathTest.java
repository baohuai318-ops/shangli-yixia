package org.unione.app;
public class GradeMathTest {
 public static void main(String[] args){
    int[] cut={0,60,61,70,75,80,85,90,95};
    for(int n=0;n<=100;n++){
        int j=0;while(j<8&&n>=cut[j+1])j++;
        if(GradeMath.points(n)!=(j==0?0:(j+1)*.5))throw new AssertionError(n);
    }
    GradeMath g=new GradeMath();g.add(0,4);g.add(3,-1);
    if(!g.mean().equals("—"))throw new AssertionError();
    g.add(3,4);g.add(1,0);
    if(!g.mean().equals("3.00"))throw new AssertionError();
    System.out.println("GradeMath passed");
 }
}