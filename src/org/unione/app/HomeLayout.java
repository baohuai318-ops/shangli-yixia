package org.unione.app;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.util.*;

/** Local display order only. The coursework list, sorting and status are unchanged. */
final class HomeLayout {
    enum Module { COURSES("\u4eca\u65e5\u8bfe\u7a0b"), EXAMS("\u8fd1\u671f\u8003\u8bd5"), ATTENDANCE("\u8fdb\u884c\u4e2d\u7684\u7b7e\u5230");final String title;Module(String title){this.title=title;} }
    private HomeLayout(){}
    private static final String ORDER="home-module-order", HIDDEN="home-module-hidden";
    static List<Module> order(SharedPreferences prefs){
        LinkedHashSet<Module> ordered=new LinkedHashSet<>();
        for(String item:prefs.getString(ORDER,"").split(","))try{ordered.add(Module.valueOf(item));}catch(IllegalArgumentException ignored){}
        ordered.addAll(Arrays.asList(Module.values()));return new ArrayList<>(ordered);
    }
    static boolean hidden(SharedPreferences prefs,Module module){return prefs.getStringSet(HIDDEN,Set.of()).contains(module.name());}
    static void edit(Activity a,SharedPreferences prefs){
        List<Module> ordered=order(prefs);Set<String> hidden=new HashSet<>(prefs.getStringSet(HIDDEN,Set.of()));
        LinearLayout layout=new LinearLayout(a);layout.setOrientation(LinearLayout.VERTICAL);int padding=Math.round(20*a.getResources().getDisplayMetrics().density);layout.setPadding(padding,0,padding,0);
        TextView hint=new TextView(a);hint.setText("\u9009\u62e9\u9996\u9875\u663e\u793a\u7684\u5361\u7247\u4e0e\u987a\u5e8f\uff1b\u4f5c\u4e1a\u53ca\u901a\u77e5\u5217\u8868\u4e0d\u53d8\u3002");hint.setTextColor(a.getColor(R.color.muted));Chrome.type(hint,13);
        LinearLayout rows=new LinearLayout(a);rows.setOrientation(LinearLayout.VERTICAL);layout.addView(hint);layout.addView(rows);
        Runnable render=new Runnable(){public void run(){rows.removeAllViews();for(int i=0;i<ordered.size();i++){
            Module module=ordered.get(i);int index=i;
            LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(Math.round(48*a.getResources().getDisplayMetrics().density));
            Switch toggle=new JellySwitch(a,"home:"+module.name());toggle.setText(module.title);Chrome.type(toggle,15);toggle.setChecked(!hidden.contains(module.name()));toggle.setOnCheckedChangeListener((v,on)->{if(on)hidden.remove(module.name());else hidden.add(module.name());});row.addView(toggle,new LinearLayout.LayoutParams(0,-2,1));
            for(int step:new int[]{-1,1}){Button button=ButtonChrome.create(a,step<0?"\u2191":"\u2193",ButtonChrome.Role.TINT);button.setContentDescription(module.title+(step<0?"\u4e0a\u79fb":"\u4e0b\u79fb"));button.setEnabled(index+step>=0&&index+step<ordered.size());button.setOnClickListener(v->{Collections.swap(ordered,index,index+step);run();});row.addView(button,new LinearLayout.LayoutParams(-2,-2));}
            rows.addView(row);
        }}};render.run();
        new AssignmentChrome.Dialog(a).setTitle("\u9996\u9875\u5e03\u5c40").setView(layout).setNegativeButton("\u53d6\u6d88",null).setNeutralButton("\u6062\u590d\u9ed8\u8ba4",(d,n)->prefs.edit().remove(ORDER).remove(HIDDEN).apply()).setPositiveButton("\u5b8c\u6210",(d,n)->{List<String> names=new ArrayList<>();for(Module module:ordered)names.add(module.name());prefs.edit().putString(ORDER,String.join(",",names)).putStringSet(HIDDEN,hidden).apply();}).show();
    }
}
