package org.unione.app;

/** Short-lived in-process camera handoff. Never authorizes a network write. */
final class ClassroomScanTicket {
    private long event,course,user,opened,deadline,captured;
    private boolean ready,active;
    private String value;
    synchronized void issue(long event,long course,long user,long now){
        clear();
        if(event<=0||course<=0||user<=0||now<0)return;
        this.event=event;this.course=course;this.user=user;
        deadline=now+30_000;ready=true;
    }
    private boolean matches(long e,long c,long u){return event==e&&course==c&&user==u;}
    synchronized boolean open(long e,long c,long u,long now){
        if(!ready||now<0||now>deadline||now<deadline-30_000||!matches(e,c,u)){clear();return false;}
        ready=false;active=true;opened=now;deadline=now+120_000;return true;
    }
    synchronized boolean record(long e,long c,long u,String raw,long now){
        if(!active||!matches(e,c,u)||raw==null||raw.isBlank()||raw.length()>8192||now<opened||now>deadline){clear();return false;}
        value=raw;captured=now;active=false;return true;
    }
    synchronized String take(long e,long c,long u,long now){
        String result=matches(e,c,u)&&value!=null&&now>=captured&&now-captured<=15_000?value:null;
        clear();return result;
    }
    synchronized void expire(long now){if(value!=null&&(now<captured||now-captured>=15_000))clear();}
    synchronized void clear(){event=course=user=opened=deadline=captured=0;ready=active=false;value=null;}
}
