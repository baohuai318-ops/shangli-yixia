package org.unione.app;

import java.time.*;
final class HomeGreeting {
    private static final String[] QUOTES={
        "今天也不必把所有事都做完。","不卷了，卷不动就休息一下。",
        "先把饭吃好，再解决世界难题。","生活不是期末考试，不需要每题都答对。",
        "努力不一定立刻有回报，休息一定有。","别急，人生不是抢课系统。",
        "有些问题，睡一觉再想也来得及。","今天有一点点进步，就已经很好了。",
        "困了就睡，地球不会因为你早睡而停转。","今天的任务：活得稍微开心一点。",
        "别把每一天都过成赶作业的最后一晚。","有些事情没做完，不代表你做得不好。",
        "先去吃饭，没什么比饿着想人生更复杂。","人生允许交白卷的地方，比你想象的多。",
        "偶尔摆烂一下，也是电量管理。","焦虑不能加学分，休息却能回血。",
        "不必每天都闪闪发光，路灯也有休息时间。","今天先做一件小事，别把自己当超级计算机。",
        "少想一分钟明天，多享受一分钟现在。","没事，人生没有撤课倒计时。",
        "能正常吃饭、睡觉、笑一笑，就很好。","你不是课表，不必每一格都填满。",
        "别人的进度条，不是你的必修课。","心情不好就散散步，顺便把烦恼走丢。",
        "明天的事，留给明天那个更有电的你。","喝口水，世界不会趁你喝水时崩溃。",
        "忙也要吃好，闲也不用内疚。","遇到难题先合上书，脑子也需要保存。",
        "慢一点没关系，至少不容易走错方向。","不妨给今天留一点没有安排的时间。",
        "保持一点懒惰，是为了忙起来更有力气。","今天没做到满分，也可以给自己及格。",
        "不要试图在晚上十一点解决整个人生。","生活不止有截止日期，还有下课后的风。",
        "你可以暂时没有答案，但不能一直没吃饭。","有些努力不显眼，有些快乐没必要很大。",
        "别太在意排名，天上的云也没有绩点。","给自己放半小时假，世界会正常运转。",
        "想不通就先去运动，重力比烦恼诚实。","今天就做今天的事，明天不用提前过。",
        "今天的你已经上线了，没必要全天满负荷。","偶尔发呆是系统维护，不是程序故障。",
        "先对自己温柔一点，别把自己逼成教务系统。","不要忘记，休息不是奖励，是必需品。",
        "没有早八的早晨，值得认真享受。","日子不是比赛，没人要求你一直冲刺。",
        "有力气就努力，没力气先充电。","今天吃饱了，已经算赢了一半。",
        "别让一门课定义你，哪怕它是数学分析。","事情做不完，饭还是要按时吃。",
        "课表可以排满，心情不必排满。","今天不求超神，稳稳过关就好。",
        "先喝水，给脑袋一点缓冲时间。","允许自己发会儿呆，灵感说不定在路上。",
        "再忙也记得看看窗外的天。","错过一班车，不代表错过整段旅程。",
        "进度条慢一点，也是在向前走。","不想卷的时候，散步也算正经事。",
        "今天的烦恼，交给明天的智慧。","事情一件件来，饭也一口口吃。",
        "书页翻不动了，就先翻个身。","满格电量不常有，低电量也能慢慢走。",
        "食堂的热饭，比空腹的斗志管用。","给自己留点空白，生活才有留白。",
        "成绩单是个记录，不是你的说明书。","不用把休息排进复杂的任务清单。",
        "有些时候，先出门晒晒太阳就够了。","别急着赶路，偶尔停下来看看校园。",
        "能和喜欢的人聊几句，今天就值了。","今天的小目标：别忘了照顾自己。",
        "日子不急着交卷，慢慢写也行。","明天的早八，今晚先不预支焦虑。",
        "没灵感就换个座位，不急着下结论。","遇到难题先画个圈，回来再聊。",
        "结束这节课，奖励自己一小段晴天。","事情再多，也得给快乐留个座位。",
        "上课带脑子，下课带心情。","困了就闭会儿眼，世界还在原地。",
        "没做完的事可以续写，别急着自责。","在校园里慢慢走，也是一种充电。",
        "别只看没完成的，还有已经走过的路。","给今天加个逗号，别急着画句号。",
        "不必每件事都做到教科书标准。","今天过得一般，也算完整的一天。",
        "找个舒服的位置，给自己缓口气。","生活没有统一进度，不必跟人抢跑。",
        "忙完了记得奖励那个坚持的自己。","快乐这门课，允许随到随学。",
        "偶尔什么都不想，也很有生活感。","不用解释所有选择，自己舒服就好。",
        "难题有无数解法，生活也不只一种。","把不急的事情先放一放，吃饭要紧。",
        "今天的一点点勇气，已经很值得。","有些答案要等风吹来，不必硬找。",
        "学业有必修，快乐没有先修课。","记得给自己的周末放个假。",
        "看不出变化也没关系，成长没有倒计时。","盯着屏幕太久啦，借走你一分钟看远处。",
        "今天别忘了说一句：辛苦了。","下课铃一响，给自己一点自由时间。",
        "没必要追赶所有人的脚步。","房间乱一点也没事，先整理心情。",
        "天气不由我们选，散步时间可以。","生活里也有不用计分的好时光。",
        "重新开始不需要挑周一。","给自己一杯热饮，世界先等一会儿。",
        "累的时候，走慢一点也不会迷路。","你不是任务列表，别把自己勾完。",
        "做不动的事先休息，做得动的慢慢来。","认真生活的人，也可以偶尔偷个懒。",
        "今天完成一件小事，就给自己点个赞。","偶尔绕路，也能看见不一样的风景。"
    };
    static String greet(LocalTime time,String fullName) {
        int h=time.getHour();
        String greeting=h<5||h>=23?"夜深了":h<11?"早上好":h<13?"中午好":h<18?"下午好":"晚上好";
        String n=fullName==null?"":fullName.strip();
        if(n.codePointCount(0,n.length())==3)n=n.substring(n.offsetByCodePoints(0,1));
        return greeting+"，"+(n.isEmpty()?"同学":n);
    }
    static int quoteCount(){return QUOTES.length;}
    record QuoteDraw(int index,String seen){}
    /** Draw uniformly from the unshown quotes and carry the entire round across restarts. */
    static QuoteDraw drawQuote(String stored,int previous,java.util.Random random){
        int count=QUOTES.length;
        char[] seen=new char[count];
        java.util.Arrays.fill(seen,'0');
        if(stored!=null&&stored.length()==count&&stored.chars().allMatch(c->c=='0'||c=='1'))
            seen=stored.toCharArray();
        int available=0;
        for(int i=0;i<count;i++)if(seen[i]=='0'&&i!=previous)available++;
        if(available==0){
            // Start a new round, keeping the previous quote eligible later, but not immediately.
            java.util.Arrays.fill(seen,'0');
            available=count-(previous>=0&&previous<count?1:0);
        }
        int pick=random.nextInt(available);
        for(int i=0;i<count;i++)if(seen[i]=='0'&&i!=previous&&pick--==0){
            seen[i]='1';
            return new QuoteDraw(i,new String(seen));
        }
        throw new IllegalStateException("No greeting available");
    }
    static String quote(int index){return QUOTES[Math.floorMod(index,QUOTES.length)];}
    static String tomorrow(Agenda.Slot first){
        if(first==null)return "明天没课";
        if(first.begin()>=720)return "明天上午没课 · 第一节 "+Agenda.format(first.begin());
        String when=first.begin()==480?"早八":first.begin()==585?"早十":Agenda.format(first.begin());
        return "明天第一节 "+when;
    }
}