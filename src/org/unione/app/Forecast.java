package org.unione.app;
import android.app.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.widget.*;
import android.view.*;
import org.json.JSONObject;
import java.util.*;

final class Forecast {
    private final Activity a;
    private final AcademicTerm now=AcademicTerm.now();
    private final List<Entry> entries=new ArrayList<>();
    private final TextView[] metrics=new TextView[3];
    private final DetailMotion.Metric[] movingMetrics=new DetailMotion.Metric[3];
    private static class Entry {
        String name; AcademicTerm term; double credits,points;
        int score=-1; boolean official; String officialGrade="";
    }
    private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(a.getColor(color));g.setCornerRadius(dp(radius));return g;
    }
    private LinearLayout column(){LinearLayout b=new LinearLayout(a);b.setOrientation(LinearLayout.VERTICAL);return b;}
    private TextView text(LinearLayout box,String value,int size,int color,boolean bold){
        TextView v=new TextView(a);Chrome.type(v,size);v.setText(value);v.setTextColor(a.getColor(color));if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0,dp(3),0,dp(3));box.addView(v,-1,-2);return v;
    }
    static AcademicTerm term(JSONObject r){
        String raw=r.optString("term").replace(" ","").replace('–','-').replace('—','-');
        return AcademicTerm.identify(raw.replaceFirst("^([0-9]{4}-[0-9]{4})([12])$","$1-$2"));
    }
    Forecast(Activity activity,LinearLayout root,List<JSONObject> grades,List<JSONObject> schedule,List<JSONObject> plan){
        a=activity;
        LinearLayout overview=new LinearLayout(a);overview.setPadding(0,dp(12),0,dp(8));root.addView(overview,-1,-2);
        String[] labels={"本学期","本学年","累计"};
        for(int i=0;i<3;i++){
            LinearLayout b=column();b.setBackground(shape(i==0?R.color.accent:R.color.tint,22));b.setPadding(dp(9),dp(12),dp(9),dp(12));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(6);overview.addView(b,lp);
            int color=i==0?R.color.on_primary:R.color.accent;text(b,labels[i],12,color,true).setGravity(Gravity.CENTER);
            metrics[i]=text(b,"—",28,color,true);metrics[i].setGravity(Gravity.CENTER);movingMetrics[i]=new DetailMotion.Metric(metrics[i]);
        }
        // Grades are only official grade-query rows. The cultivation plan is only used to infer unique credits.
        Set<String> known=new HashSet<>(),current=new HashSet<>();
        for(JSONObject r:GradeAttempts.effective(grades)){
            AcademicTerm term=term(r);String name=r.optString("name");
            String identity=(term==null?r.optString("term"):term.key())+"|"+(r.optString("code").isBlank()?name:r.optString("code"));
            if(name.isBlank()||!known.add(identity))continue;
            Entry x=new Entry();x.name=name;x.term=term;x.credits=r.optDouble("credit",0);x.score=r.optInt("grade",-1);x.points=GradeAttempts.effectivePoints(r);
            x.officialGrade=r.optString("grade").trim();x.official=ForecastPolicy.reported(x.officialGrade,x.points,r.optString("studyStatus"));
            if(x.official&&x.points<0&&x.score>=0&&x.score<=100)x.points=GradeMath.points(x.score);
            entries.add(x);if(now.equals(term))current.add(RegistrarPlanDirect.courseKey(r));
        }
        for(JSONObject r:schedule){
            if(!now.equals(term(r)))continue;
            String name=r.optString("name");if(name.isBlank()||!current.add(RegistrarPlanDirect.courseKey(r)))continue;
            Entry x=new Entry();x.name=name;x.term=now;x.credits=r.optDouble("credit",0);x.points=-1;
            Set<Double> weights=new HashSet<>();
            for(JSONObject row:plan)if(RegistrarPlanDirect.matches(r,row)&&row.optDouble("credit",0)>0)weights.add(row.optDouble("credit"));
            if(x.credits<=0&&weights.size()==1)x.credits=weights.iterator().next();
            // If the current-term plan itself has a real grade, lock it; do not add plan rows to GPA.
            for(JSONObject row:plan)if(RegistrarPlanDirect.matches(r,row)&&now.equals(term(row))&&ForecastPolicy.reported(row.optString("grade"),row.optDouble("gpa",-1),row.optString("studyStatus"))){
                x.official=true;x.officialGrade=row.optString("grade");x.points=-1;break;
            }
            entries.add(x);
        }
        List<Entry> toEstimate=new ArrayList<>(),locked=new ArrayList<>();
        for(Entry x:entries){
            if(ForecastPolicy.editable(now,x.term,x.official))toEstimate.add(x);
            else if(x.official)locked.add(x);
        }
        locked.sort(Comparator.comparing((Entry x)->x.term==null?"":x.term.key()).reversed());
        TextView head=text(root,"本学期 · 待出分",18,R.color.ink,true);head.setPadding(0,dp(12),0,dp(6));
        if(toEstimate.isEmpty())text(root,"暂无确认的待出分课程，请同步本学期课表。",14,R.color.muted,false);
        grid(root,toEstimate,true);
        if(!locked.isEmpty()){TextView section=text(root,"正式成绩",18,R.color.ink,true);section.setPadding(0,dp(12),0,dp(6));grid(root,locked,false);}
        refresh();
    }
    void grid(LinearLayout root,List<Entry> rows,boolean editable){
        for(int i=0;i<rows.size();i+=2){
            LinearLayout line=new LinearLayout(a);line.setPadding(0,0,0,dp(8));root.addView(line,-1,-2);
            for(int j=0;j<2;j++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(j==1)lp.leftMargin=dp(8);
                if(i+j>=rows.size()){line.addView(new View(a),lp);continue;}
                Entry e=rows.get(i+j);
                LinearLayout card=column();card.setPadding(dp(12),dp(12),dp(12),dp(10));card.setMinimumHeight(dp(116));card.setBackground(shape(R.color.surface,20));line.addView(card,lp);
                TextView title=text(card,e.name,15,R.color.ink,true);title.setMaxLines(2);title.setMinLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                TextView result=text(card,"",22,editable?R.color.accent:R.color.muted,true);
                TextView detail=text(card,"",12,R.color.muted,false);
                Runnable update=()->{
                    if(editable){result.setText(e.score<0?"待预估":e.score+" 分");detail.setText((e.credits>0?e.credits+" 学分":"待填学分")+(e.points>=0?" · "+e.points+" 绩点":" · 点击调整"));}
                    else {result.setText(e.officialGrade.isBlank()?"已出分":e.officialGrade);detail.setText("已锁定"+(e.points>=0?" · "+e.points+" 绩点":""));}
                    refresh();
                };
                update.run();
                if(editable){card.setFocusable(true);card.setContentDescription(e.name+" 预估成绩");card.setOnClickListener(v->edit(e,update));}
            }
        }
    }
    void edit(Entry e,Runnable update){
        if(!ForecastPolicy.editable(now,e.term,e.official))return;
        Dialog dialog=new Dialog(a);
        LinearLayout box=column();box.setPadding(dp(20),dp(18),dp(20),dp(16));box.setBackground(shape(R.color.surface,28));
        text(box,e.name,20,R.color.ink,true);
        TextView value=text(box,e.score<0?"拖动预估成绩":e.score+" 分  ·  "+e.points+" 绩点",28,R.color.accent,true);
        if(e.credits<=0){
            EditText credit=new EditText(a);credit.setHint("输入本课程学分");credit.setInputType(8194);box.addView(credit);
            credit.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable s){try{double x=Double.parseDouble(s.toString());e.credits=x>0&&x<=30?x:0;}catch(Exception ex){e.credits=0;}update.run();}
            });
        }
        ForecastScoreSlider bar=new ForecastScoreSlider(a);bar.setMax(100);bar.setProgress(e.score<0?60:e.score);bar.setContentDescription(e.name+" 预估分数");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){ set(b.getProgress()); }
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int score,boolean user){b.invalidate();if(user)set(score);}
            void set(int score){e.score=score;e.points=GradeMath.points(score);value.setText(score+" 分 · "+e.points+" 绩点");update.run();}
        });box.addView(bar,-1,bar.preferredHeight());
        TextView done=text(box,"完成",16,R.color.on_primary,true);done.setGravity(Gravity.CENTER);done.setMinimumHeight(dp(48));done.setBackground(shape(R.color.accent,24));done.setOnClickListener(v->dialog.dismiss());
        dialog.setContentView(box);dialog.setCanceledOnTouchOutside(true);dialog.show();
        if(dialog.getWindow()!=null){
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(Math.min(dp(380),a.getResources().getDisplayMetrics().widthPixels-dp(40)),-2);
        }
    }
    private void refresh(){
        GradeMath period=new GradeMath(),year=new GradeMath(),all=new GradeMath();
        for(Entry e:entries){all.add(e.credits,e.points);if(e.term!=null&&e.term.year()==now.year())year.add(e.credits,e.points);if(now.equals(e.term))period.add(e.credits,e.points);}
        movingMetrics[0].set(period.mean());movingMetrics[1].set(year.mean());movingMetrics[2].set(all.mean());
    }
}