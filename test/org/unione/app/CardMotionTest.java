package org.unione.app;

public final class CardMotionTest {
    private static int checks;

    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("check " + checks);
    }

    private static void near(float actual, float expected) {
        check(Math.abs(actual-expected) <= .501f); // outline insets round to pixels
    }

    private static void verify(int[] bounds) {
        int w = bounds[4], h = bounds[5];
        CardMotion m = CardMotion.from(bounds,w,h);
        check(m != null);
        for (int i=0; i<=200; i++) {
            // Enter then reverse, including non-monotonic progress during a swipe.
            float f = Math.min(i,200-i) / 100f;
            m.seek(f);
            float halfW = (w*.5f-m.clipX)*m.scale, halfH = (h*.5f-m.clipY)*m.scale;
            near(w*.5f+m.tx-halfW, bounds[0]*(1-f));
            near(h*.5f+m.ty-halfH, bounds[1]*(1-f));
            near(w*.5f+m.tx+halfW, bounds[2]*(1-f)+w*f);
            near(h*.5f+m.ty+halfH, bounds[3]*(1-f)+h*f);
            check(m.clipX >= 0 && m.clipY >= 0 && m.alpha >= 0 && m.alpha <= 1);
        }
        m.seek(1.2f);
        check(m.alpha==1 && m.scale==1 && m.tx==0 && m.ty==0 && m.clipX==0 && m.clipY==0);
        m.seek(-.5f);
        check(m.alpha==0 && m.open==0);
    }

    public static void main(String[] args) {
        verify(new int[]{142,580,322,900,1080,2400});
        verify(new int[]{0,0,121,43,1080,2400});
        verify(new int[]{911,2280,1080,2400,1080,2400});
        verify(new int[]{0,275,2400,415,2400,1080});
        verify(new int[]{33,0,208,795,411,797});
        verify(new int[]{0,0,411,797,411,797});
        check(CardMotion.from(null,100,200)==null);
        check(CardMotion.from(new int[]{1,2,3,4},100,200)==null);
        check(CardMotion.from(new int[]{1,2,3,4,200,100},100,200)==null);
        check(CardMotion.from(new int[]{-1,2,3,4,100,200},100,200)==null);
        check(CardMotion.from(new int[]{1,2,3,201,100,200},100,200)==null);
        check(CardMotion.from(new int[]{1,2,1,4,100,200},100,200)==null);
        System.out.println("CardMotionTest: "+checks+" checks passed");
    }
}
