package org.unione.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.provider.CalendarContract;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.util.*;

/** Native grouped settings; no calendar, location, contacts or exact-alarm permission. */
final class ReminderSettings {
    enum Kind {
        CLASS("课前提醒","class",10), EXAM("考试提醒","exam",30),
        TASK("待办截止提醒","task",60), SCHEDULE("日程提醒","schedule",10);
        final String label,key;final int suggested;
        Kind(String label,String key,int suggested){this.label=label;this.key=key;this.suggested=suggested;}
        String setting(){return "reminder-lead-"+key;}
        String last(){return "reminder-last-"+key;}
    }
    static final String HIDE_WEEKEND="timetable-hide-weekend";
    static final String COMPACT_PERIODS="timetable-compact-periods";
    static final int[] LEADS={5,10,15,30,60,120,1440};

    private ReminderSettings(){}
    static boolean validLead(int value){if(value==0)return true;for(int a:LEADS)if(a==value)return true;return false;}
    /** Migrate legacy class/task lead lazily; exam and agenda are opt-in. */
    static int lead(SharedPreferences p,Kind kind){
        int value=p.contains(kind.setting())?p.getInt(kind.setting(),0):
                kind==Kind.CLASS||kind==Kind.TASK?p.getInt(Reminders.CONFIG,0):0;
        return validLead(value)?value:0;
    }
    static boolean enabled(SharedPreferences p,Kind kind){return lead(p,kind)>0;}
    static void set(SharedPreferences p,Kind kind,int minutes){
        if(!validLead(minutes))return;
        int old=lead(p,kind);SharedPreferences.Editor e=p.edit().putInt(kind.setting(),minutes);
        if(minutes>0)e.putInt(kind.last(),minutes);else if(old>0)e.putInt(kind.last(),old);
        e.apply();
    }
    static int priorLead(SharedPreferences p,Kind kind){int n=p.getInt(kind.last(),kind.suggested);return n>0&&validLead(n)?n:kind.suggested;}
    static String leadLabel(int minutes){return minutes<=0?"关闭":minutes>=1440?"提前 "+minutes/1440+" 天":minutes>=60&&minutes%60==0?"提前 "+minutes/60+" 小时":"提前 "+minutes+" 分钟";}
    private static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private static TextView text(Activity a,String value,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(value);Chrome.type(t,size);t.setTextColor(a.getColor(color));if(bold)t.setTypeface(null,1);return t;}
    private static GradientDrawable bg(Activity a,int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(a.getColor(color));g.setCornerRadius(dp(a,radius));return g;}
    private static LinearLayout column(Activity a){LinearLayout l=new LinearLayout(a);l.setOrientation(1);return l;}
    private static LinearLayout card(Activity a,LinearLayout parent){LinearLayout b=column(a);b.setBackground(bg(a,R.color.surface,22));b.setPadding(dp(a,16),dp(a,12),dp(a,16),dp(a,12));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(a,12);parent.addView(b,lp);return b;}
    private static Button button(Activity a,String label,Runnable action){Button b=new Button(a);b.setText(label);b.setAllCaps(false);b.setTextColor(a.getColor(R.color.accent));b.setElevation(0);b.setStateListAnimator(null);b.setBackground(bg(a,R.color.tint,18));b.setOnClickListener(v->action.run());return b;}
    private static void section(Activity a,LinearLayout root,String label){TextView t=text(a,label,18,R.color.ink,true);t.setPadding(0,dp(a,12),0,dp(a,8));root.addView(t);}
    private static void description(Activity a,LinearLayout root,String label){TextView t=text(a,label,13,R.color.muted,false);t.setPadding(0,dp(a,5),0,dp(a,8));root.addView(t);}
    private static Switch toggle(Activity a,String label,boolean checked){
        Switch s=new Switch(a);s.setText(label);Chrome.type(s,16);s.setTextColor(a.getColor(R.color.ink));
        s.setPadding(0,dp(a,6),0,dp(a,6));s.setChecked(checked);
        s.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{a.getColor(R.color.accent),a.getColor(R.color.surface)}));
        return s;
    }
    private static void separator(Activity a,LinearLayout group){View v=new View(a);v.setBackgroundColor(a.getColor(R.color.rule));group.addView(v,-1,Math.max(1,dp(a,1)));}
    private static LinearLayout row(Activity a){LinearLayout r=new LinearLayout(a);r.setGravity(Gravity.CENTER_VERTICAL);r.setMinimumHeight(dp(a,52));r.setPadding(0,dp(a,7),0,dp(a,7));return r;}
    private static TextView value(Activity a,String value){TextView t=text(a,value,14,R.color.muted,false);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);t.setPadding(dp(a,12),dp(a,4),0,dp(a,4));return t;}
    private static void switchRow(Activity a,LinearLayout group,String label,boolean checked,java.util.function.Consumer<Boolean> action){
        LinearLayout r=row(a);TextView name=text(a,label,16,R.color.ink,false);r.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=toggle(a,"",checked);sw.setContentDescription(label);r.addView(sw,new LinearLayout.LayoutParams(-2,-2));
        sw.setOnCheckedChangeListener((v,on)->action.accept(on));r.setOnClickListener(v->sw.setChecked(!sw.isChecked()));group.addView(r,-1,-2);
    }
    /** Grouped rows, one primary switch per reminder and time text only when enabled. */
    static void render(Activity a,LinearLayout parent,SharedPreferences prefs,Runnable changed,Runnable requestNotifications){
        section(a,parent,"提醒设置");LinearLayout group=card(a,parent);
        for(Kind kind:new Kind[]{Kind.CLASS,Kind.EXAM,Kind.TASK}){
            LinearLayout line=row(a);
            LinearLayout labels=column(a);TextView title=text(a,kind.label,16,R.color.ink,false);labels.addView(title);
            TextView timing=text(a,leadLabel(lead(prefs,kind))+"  ›",13,R.color.accent,false);timing.setVisibility(enabled(prefs,kind)?View.VISIBLE:View.GONE);labels.addView(timing);
            labels.setPadding(0,0,dp(a,8),0);line.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            Switch sw=toggle(a,"",enabled(prefs,kind));sw.setContentDescription(kind.label);line.addView(sw,new LinearLayout.LayoutParams(-2,-2));group.addView(line,-1,-2);
            labels.setOnClickListener(v->{if(sw.isChecked())chooseLead(a,prefs,kind,changed);else sw.setChecked(true);});
            sw.setOnCheckedChangeListener((v,on)->{set(prefs,kind,on?priorLead(prefs,kind):0);timing.setText(leadLabel(lead(prefs,kind))+"  ›");timing.setVisibility(on?View.VISIBLE:View.GONE);changed.run();});
            if(kind!=Kind.TASK)separator(a,group);
        }
        if(!Reminders.systemAllowed(a)&&requestNotifications!=null){
            separator(a,group);LinearLayout line=row(a);line.addView(text(a,"系统通知未授权",14,R.color.muted,false),new LinearLayout.LayoutParams(0,-2,1));TextView open=text(a,"开启  ›",14,R.color.accent,true);line.addView(open,-2,-2);line.setOnClickListener(v->requestNotifications.run());group.addView(line,-1,-2);
        }
    }
    private static void chooseLead(Activity a,SharedPreferences p,Kind kind,Runnable changed){
        String[] values=new String[LEADS.length];int index=-1;for(int i=0;i<LEADS.length;i++){values[i]=leadLabel(LEADS[i]);if(lead(p,kind)==LEADS[i])index=i;}
        new AlertDialog.Builder(a).setTitle(kind.label).setSingleChoiceItems(values,index,(dialog,n)->{set(p,kind,LEADS[n]);dialog.dismiss();changed.run();})
                .setNegativeButton("取消",null).show();
    }

    /** Optional explicit click: opens the user's system calendar editor, never writes directly. */
    static void calendarEditor(Activity a,String title,long begin,long end){
        if(title==null||title.isBlank()||begin<=0||end<=begin)return;
        Intent i=new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE,title).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,end);
        try{a.startActivity(i);}catch(Exception ex){Toast.makeText(a,"未找到系统日历应用",Toast.LENGTH_SHORT).show();}
    }

    static int tableDays(SharedPreferences p){return p.getBoolean(HIDE_WEEKEND,false)?5:7;}
    /** Compact option never hides an actual lesson ending in period 13. */
    static int tablePeriods(SharedPreferences p,int lastVisibleLesson){return p.getBoolean(COMPACT_PERIODS,false)&&lastVisibleLesson<=12?12:13;}
    static LocalDate monday(LocalDate day){return day.minusDays(day.getDayOfWeek().getValue()-1);}
    static LocalDate startForWeek(LocalDate day,int week){if(week<1||week>30)throw new IllegalArgumentException("Unsupported week");return monday(day).minusWeeks(week-1);}
    static int weekAt(LocalDate day,LocalDate start){return Math.toIntExact((monday(day).toEpochDay()-monday(start).toEpochDay())/7+1);}
    static void renderTimetable(Activity a,LinearLayout parent,SharedPreferences p,LocalDate termStart,Runnable changed){
        section(a,parent,"课程表设置");LinearLayout box=card(a,parent);
        TextView semester=text(a,TeachingCalendar.termFor(LocalDate.now(AcademicTerm.SHANGHAI)).label(),13,R.color.muted,false);semester.setPadding(0,dp(a,2),0,dp(a,6));box.addView(semester);
        switchRow(a,box,"隐藏周末",p.getBoolean(HIDE_WEEKEND,false),on->{p.edit().putBoolean(HIDE_WEEKEND,on).apply();changed.run();});
        separator(a,box);
        switchRow(a,box,"隐藏空白第13节",p.getBoolean(COMPACT_PERIODS,false),on->{p.edit().putBoolean(COMPACT_PERIODS,on).apply();changed.run();});
        separator(a,box);
        LocalDate today=LocalDate.now(AcademicTerm.SHANGHAI);
        AcademicTerm term=TeachingCalendar.termFor(today);TeachingCalendar.TermWeeks calendar=TeachingCalendar.verified(term);
        if(calendar!=null){
            int current=calendar.weekOf(today);
            LinearLayout week=row(a);week.addView(text(a,"学校校历周次",16,R.color.ink,false),new LinearLayout.LayoutParams(0,-2,1));
            week.addView(value(a,current==0?"假期":"第 "+current+" / "+calendar.weeks()+" 周"),-2,-2);box.addView(week,-1,-2);
            description(a,box,"依据学校学年校历限定本学期周次；其他学期请从课程表切换。");
        }else{
            int current=termStart.toEpochDay()==0?1:Math.max(1,Math.min(24,weekAt(today,termStart)));
            LinearLayout week=row(a);week.addView(text(a,"校正当前周次",16,R.color.ink,false),new LinearLayout.LayoutParams(0,-2,1));week.addView(value(a,"第 "+current+" 周  ›"),-2,-2);box.addView(week,-1,-2);
            week.setOnClickListener(v->{
                NumberPicker n=new NumberPicker(a);n.setMinValue(1);n.setMaxValue(24);n.setValue(current);
                new AssignmentChrome.Dialog(a).setTitle("当前为第几教学周").setView(n).setNegativeButton("取消",null).setPositiveButton("保存",(d,k)->{
                    p.edit().putLong("start-"+term.key(),startForWeek(today,n.getValue()).toEpochDay()).apply();changed.run();
                }).show();
            });
            description(a,box,"尚无该学期官方校历，校正仅改变本机课表显示。");
        }
    }
}