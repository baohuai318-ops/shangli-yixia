package org.unione.app;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class DetailActivity extends CardActivity {
    public static final class FromCard extends DetailActivity {}
    LinearLayout root,toolbar,content;
    private boolean animateProgress;private ScrollView scroll;
    static void open(Activity a,String title,String type,JSONObject... data){
        Intent i=new Intent(a,DetailActivity.class).putExtra("title",title).putExtra("type",type);
        if(data.length>0)i.putExtra("data",data[0].toString());
        a.startActivity(i);a.overridePendingTransition(R.anim.push,android.R.anim.fade_out);
    }
    static void lines(Activity a,String title,List<String> items){
        linesFrom(a,null,title,items);
    }
    static void linesFrom(Activity a,View from,String title,List<String> items){
        Intent i=new Intent(a,from==null?DetailActivity.class:FromCard.class).putExtra("title",title).putExtra("type","list")
            .putStringArrayListExtra("items",new ArrayList<>(items));
        if(from!=null){launch(a,from,i,-1);return;}
        a.startActivity(i);a.overridePendingTransition(R.anim.push,android.R.anim.fade_out);
    }
    static void choose(Activity a,String title,int req,String[] names,boolean[] active,String[] ids){
        Intent i=new Intent(a,DetailActivity.class).putExtra("title",title).putExtra("type","choose")
            .putExtra("options",names).putExtra("active",active).putExtra("ids",ids);
        a.startActivityForResult(i,req);a.overridePendingTransition(R.anim.push,android.R.anim.fade_out);
    }
    private void options(){
        scrolling();
        String[] names=getIntent().getStringArrayExtra("options");
        boolean[] active=getIntent().getBooleanArrayExtra("active");
        if(active!=null)content.addView(label("勾选本学期课程，其余课程将跳过。",14,R.color.muted));
        for(int i=0;i<names.length;i++){
            final int n=i;
            LinearLayout c=card(R.color.surface);
            if(active==null){
                TextView label=label(names[i],16,R.color.ink);c.addView(label);
                c.setForeground(getDrawable(android.R.drawable.list_selector_background));
                c.setOnClickListener(v->{setResult(RESULT_OK,new Intent().putExtra("option",names[n]).putExtra("index",n));finish();});
            }else{
                CheckBox check=new CheckBox(this);check.setText(names[n]);check.setChecked(active[n]);c.addView(check);
                check.setOnCheckedChangeListener((v,on)->active[n]=on);
            }
        }
        if(active!=null){
            Button apply=ButtonChrome.create(this,"保存并刷新",ButtonChrome.Role.PRIMARY);apply.setOnClickListener(v->{
                setResult(RESULT_OK,new Intent().putExtra("active",active).putExtra("ids",getIntent().getStringArrayExtra("ids")));finish();
            });content.addView(apply);
        }
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(1);return v;}
    TextView label(String s,int size,int color){
        TextView v=new TextView(this);v.setText(s);Chrome.type(v,size);v.setTextColor(getColor(color));
        v.setPadding(0,dp(4),0,dp(4));if(size>=18)v.setTypeface(null,1);return v;
    }
    ImageButton button(int id,String desc,Runnable callback){
        ImageButton b=new ImageButton(this);b.setImageResource(id);b.setColorFilter(getColor(R.color.accent));
        b.setContentDescription(desc);GradientDrawable fill=new GradientDrawable();fill.setColor(getColor(R.color.tint));fill.setCornerRadius(dp(22));b.setBackground(fill);
        b.setOnClickListener(v->callback.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.leftMargin=dp(10);lp.rightMargin=dp(8);toolbar.addView(b,lp);return b;
    }
    LinearLayout card(int color){
        LinearLayout c=column();GradientDrawable bg=new GradientDrawable();bg.setColor(getColor(color));bg.setCornerRadius(dp(24));c.setBackground(bg);
        c.setPadding(dp(16),dp(12),dp(16),dp(12));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);content.addView(c,lp);return c;
    }
    void scrolling(){
        scroll=new ScrollView(this);scroll.setId(0x00715001);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        content=column();content.setPadding(dp(16),dp(12),dp(16),dp(16));scroll.addView(content);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);animateProgress=state==null;
        root=column();root.setBackgroundColor(getColor(R.color.paper));
        toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setMinimumHeight(dp(56));root.addView(toolbar,-1,-2);
        button(R.drawable.back,"返回",this::returnToCard);
        TextView title=label(getIntent().getStringExtra("title"),20,R.color.ink);
        title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Chrome.install(this,root);
        String type=getIntent().getStringExtra("type");
        if("choose".equals(type)){options();return;}
        if("calendar".equals(type)){new CalendarViewer(this,state);return;}
        if("map".equals(type)){CampusPages.map(this);return;}
        if("list".equals(type)){
            scrolling();List<String> items=getIntent().getStringArrayListExtra("items");
            if(items.isEmpty())content.addView(label("暂无对应记录",16,R.color.muted));
            for(String line:items){
                LinearLayout c=card(R.color.surface);String[] parts=line.split("\n",2);
                c.addView(label(parts[0],18,R.color.ink));if(parts.length>1)c.addView(label(parts[1],16,R.color.muted));
            }
            return;
        }
        try{
            JSONObject data=new JSONObject(getIntent().getStringExtra("data"));
            module(data);
        }catch(JSONException e){root.addView(label("无法读取记录，请返回重新同步",16,R.color.warning));}
    }
    static List<JSONObject> rows(JSONObject o,String key)throws JSONException{
        List<JSONObject> list=new ArrayList<>();JSONArray a=o.getJSONArray(key);
        for(int i=0;i<a.length();i++)list.add(a.getJSONObject(i));return list;
    }
    static String number(JSONObject o,String key){return o.optString(key,"—").replaceFirst("[.]0$","");}
    static String studyNumber(double x){return java.math.BigDecimal.valueOf(x).stripTrailingZeros().toPlainString();}
    void progress(LinearLayout group,JSONObject row,double inStudy,boolean known,boolean satisfied){
        double required=row.optDouble("required",0),got=row.optDouble("earned",0);int shade=getColor(R.color.secondary);
        View bar=new View(this){
          final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
          float fraction=1;android.animation.ValueAnimator animator;boolean played;
          @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(!played&&animateProgress&&required>0&&DetailMotion.enabled()){
            played=true;fraction=0;animator=DetailMotion.animate(0,1,350,a->{fraction=(float)a.getAnimatedValue();invalidate();});}}
          @Override protected void onDetachedFromWindow(){if(animator!=null)animator.cancel();fraction=1;super.onDetachedFromWindow();}

          @Override protected void onDraw(Canvas canvas){float w=getWidth(),h=getHeight(),r=h/2;p.setColor(getColor(R.color.rule));canvas.drawRoundRect(0,0,w,h,r,r,p);if(required<=0)return;
            float a=(float)Math.min(1,Math.max(0,got/required))*w*fraction,b=(float)Math.min(1,Math.max(0,(got+inStudy)/required))*w*fraction;Path clip=new Path();clip.addRoundRect(0,0,w,h,r,r,Path.Direction.CW);canvas.save();canvas.clipPath(clip);p.setColor(Color.argb(92,Color.red(shade),Color.green(shade),Color.blue(shade)));canvas.drawRect(0,0,b,h,p);p.setColor(shade);canvas.drawRect(0,0,a,h,p);canvas.restore();}
        };bar.setContentDescription("深色已获，浅色在修");if(row.has("left"))group.addView(bar,-1,dp(12));group.addView(label("已获 "+number(row,"earned")+" + 在修 "+(known?studyNumber(inStudy):"—")+" / "+number(row,"required")+" 学分",14,R.color.secondary));
        group.addView(label(RegistrarPlanDirect.status(row,satisfied),13,R.color.muted));
    }
    static double moduleStudy(JSONObject row,List<JSONObject> groups,JSONObject map){
        if(map==null)return 0;int index=groups.indexOf(row),depth=row.optInt("depth");Set<String> titles=new HashSet<>();titles.add(RegistrarPlanDirect.moduleKey(row));
        for(int i=index+1;i<groups.size()&&groups.get(i).optInt("depth")>depth;i++)titles.add(RegistrarPlanDirect.moduleKey(groups.get(i)));
        double value=0;for(String t:titles)value+=map.optDouble(t,0);return value;
    }
    void module(JSONObject o)throws JSONException{
        scrolling();JSONObject top=o.getJSONObject("top");LinearLayout hero=card(R.color.mint);
        List<JSONObject> groups=rows(o,"children");groups.add(0,top);List<JSONObject> plan=rows(o,"plan");
        JSONObject map=o.optJSONObject("studyingByModule");boolean known=o.optBoolean("studyingKnown");
        double topStudy=moduleStudy(top,groups,map);
        hero.addView(label(number(top,"earned")+" + "+(known?studyNumber(topStudy):"—")+" / "+number(top,"required")+" 学分",26,R.color.ink));
        progress(hero,top,topStudy,known,RegistrarPlanDirect.moduleSatisfied(top,groups));
        if(!o.optBoolean("detailsVerified"))hero.addView(label("课程明细为缓存或部分读取，在修学分尚未完整核实。",13,R.color.muted));
        Set<String> active=new HashSet<>();JSONArray current=o.optJSONArray("active");if(current!=null)for(int k=0;k<current.length();k++)active.add(current.optString(k));
        for(JSONObject group:groups){
            List<JSONObject> matches=new ArrayList<>();
            for(JSONObject r:plan)if(RegistrarPlanDirect.moduleKey(group).equals(RegistrarPlanDirect.moduleKey(r)))matches.add(r);
            if(group==top&&matches.isEmpty())continue;
            LinearLayout c=card(R.color.surface);JSONObject labels=o.optJSONObject("moduleLabels");c.addView(label(labels==null?group.getString("title"):labels.optString(RegistrarPlanDirect.moduleKey(group),group.getString("title")),18,R.color.ink));
            if(group!=top)progress(c,group,moduleStudy(group,groups,map),known,RegistrarPlanDirect.moduleSatisfied(group,groups));
            matches.sort(Comparator.comparingDouble(r->r.optDouble("gpa",-1)));
            for(JSONObject row:matches){
                View line=new View(this);line.setBackgroundColor(getColor(R.color.rule));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=lp.bottomMargin=dp(8);c.addView(line,lp);
                c.addView(label(row.optString("name"),16,R.color.ink));
                String grade=row.optString("grade"),status=row.optString("studyStatus");
                c.addView(label(number(row,"credit")+" 学分  "+row.optString("requirement"),14,R.color.muted));
                boolean graded=ForecastPolicy.reported(grade,row.optDouble("gpa",-1),"");
                boolean inProgress=o.optBoolean("detailsVerified")&&(active.contains(RegistrarPlanDirect.courseKey(row))||(!graded&&
                    (AcademicTerm.now().equals(Forecast.term(row))&&status.matches(".*(在修|在读|修读中|正在修读).*"))));
                TextView tag=label(inProgress?"本学期在修":graded?"成绩 "+(grade.isBlank()?"已出分":grade):status.isBlank()?"暂无成绩":status,14,inProgress?R.color.secondary:graded?R.color.grade_blue:R.color.muted);
                if(graded||inProgress){
                    GradientDrawable chip=new GradientDrawable();chip.setCornerRadius(dp(12));chip.setColor(getColor(inProgress?R.color.mint:R.color.grade_tint));
                    tag.setBackground(chip);tag.setPadding(dp(10),dp(4),dp(10),dp(4));
                }
                c.addView(tag,-2,-2);
            }
        }
        content.addView(label("学分以教务认定为准。未见成绩的课程可能在读或尚未选修。",14,R.color.muted));
    }
    Bitmap pending;
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        Bitmap bitmap=pending;pending=null;
        if(req==71&&result==RESULT_OK&&bitmap!=null&&data!=null){
            CalendarViewer.io.execute(()->{
                try{CalendarViewer.write(getContentResolver(),data.getData(),bitmap);runOnUiThread(()->Operations.message(this,"已保存图片"));}
                catch(Exception e){runOnUiThread(()->Operations.message(this,"保存失败，请重试"));}
            });
        }
    }
    @Override public void finish(){super.finish();if(!(this instanceof FromCard))overridePendingTransition(android.R.anim.fade_in,R.anim.pop);}
}