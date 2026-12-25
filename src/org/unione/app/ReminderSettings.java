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
    /** Add independently functional school reminders and their lead-time controls. */
    static void render(Activity a,LinearLayout parent,SharedPreferences prefs,Runnable changed,Runnable requestNotifications){
        section(a,parent,"提醒设置");LinearLayout group=card(a,parent);
        for(Kind kind:new Kind[]{Kind.CLASS,Kind.EXAM,Kind.TASK}){
            LinearLayout line=new LinearLayout(a);line.setGravity(Gravity.CENTER_VERTICAL);
            Switch sw=toggle(a,kind.label,enabled(prefs,kind));line.addView(sw,new LinearLayout.LayoutParams(0,-2,1));
            Button timing=button(a,leadLabel(lead(prefs,kind)),()->chooseLead(a,prefs,kind,changed));
            timing.setEnabled(sw.isChecked());line.addView(timing,-2,-2);group.addView(line,-1,-2);
            sw.setOnCheckedChangeListener((v,on)->{
                set(prefs,kind,on?priorLead(prefs,kind):0);timing.setText(leadLabel(lead(prefs,kind)));timing.setEnabled(on);
                changed.run();
            });
            if(kind!=Kind.TASK){View rule=new View(a);rule.setBackgroundColor(a.getColor(R.color.rule));group.addView(rule,-1,Math.max(1,dp(a,1)));}
        }
        if(!Reminders.systemAllowed(a)){
            description(a,group,"系统通知权限未开启，提醒无法送达。");
            if(requestNotifications!=null)group.addView(button(a,"开启系统通知",requestNotifications),-1,-2);
        }
        description(a,parent,"各类提醒独立生效；系统省电、休眠可能使提醒延迟。新增作业/成绩更新通知与到期提醒分开。");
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
        description(a,box,AcademicTerm.now().label()+" · 依据已同步教务课表");
        Switch weekend=toggle(a,"隐藏周末",p.getBoolean(HIDE_WEEKEND,false));box.addView(weekend,-1,-2);
        weekend.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean(HIDE_WEEKEND,on).apply();changed.run();});
        description(a,box,"仅改变周课表显示，不关闭周末课程提醒。");
        Switch compact=toggle(a,"隐藏末尾空白第13节",p.getBoolean(COMPACT_PERIODS,false));box.addView(compact,-1,-2);
        compact.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean(COMPACT_PERIODS,on).apply();changed.run();});
        description(a,box,"实际有第13节课程时仍显示完整课表。");
        LocalDate today=LocalDate.now(AcademicTerm.SHANGHAI);int current=termStart.toEpochDay()==0?1:Math.max(1,Math.min(30,weekAt(today,termStart)));
        box.addView(button(a,"校正当前周次（第 "+current+" 周）",()->{
            NumberPicker n=new NumberPicker(a);n.setMinValue(1);n.setMaxValue(30);n.setValue(current);
            new AlertDialog.Builder(a).setTitle("当前为第几教学周").setView(n).setNegativeButton("取消",null).setPositiveButton("保存",(d,k)->{
                p.edit().putLong("start-"+AcademicTerm.now().key(),startForWeek(today,n.getValue()).toEpochDay()).apply();changed.run();
            }).show();
        }),-1,-2);
        description(a,box,"校正仅更改本机当前学期周次，不修改学校记录。");
    }
}
