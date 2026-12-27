package org.unione.app;

import java.util.*;
import org.json.*;

/** JVM test of the module UI's actual aggregation helper, no Activity instantiation. */
public final class RegistrarPlanModuleUiTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError("module UI grouping");}
    private static JSONObject node(String id,String parent,String title,int depth)throws JSONException{
        return new JSONObject().put("moduleId",id).put("parentId",parent).put("title",title).put("depth",depth).put("passed",true).put("left",0);
    }
    public static void main(String[] args)throws Exception{
        JSONObject first=node("A","ROOT","方向一",1),left=node("AL","A","任选课",2);
        JSONObject second=node("B","ROOT","方向二",1),right=node("BL","B","任选课",2);
        List<JSONObject> groups=List.of(first,left,second,right);
        JSONObject study=new JSONObject().put(RegistrarPlanDirect.moduleKey(left),2.5).put(RegistrarPlanDirect.moduleKey(right),3.5);
        check(DetailActivity.moduleStudy(first,groups,study)==2.5);
        check(DetailActivity.moduleStudy(second,groups,study)==3.5);
        check(DetailActivity.moduleStudy(left,groups,study)==2.5&&DetailActivity.moduleStudy(right,groups,study)==3.5);
        Map<String,String> labels=RegistrarPlanDirect.moduleLabels(groups);
        check(labels.get(RegistrarPlanDirect.moduleKey(left)).contains("方向一"));
        check(labels.get(RegistrarPlanDirect.moduleKey(right)).contains("方向二"));
        check(RegistrarPlanDirect.moduleSatisfied(first,groups));
        left.put("passed",false);check(!RegistrarPlanDirect.moduleSatisfied(first,groups)&&RegistrarPlanDirect.moduleSatisfied(second,groups));
        System.out.println("RegistrarPlanModuleUiTest: 7 checks passed");
    }
}
