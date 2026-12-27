package org.unione.app;

import org.json.JSONObject;

/** Synthetic compatibility fixtures. No school account or invented official values. */
class RegistrarPlanShapeRecoveryTest {
    private static int count;
    static void check(boolean condition) { count++; if(!condition) throw new AssertionError("case "+count); }
    static void rejects(String html) throws Exception {
        boolean rejected=false;
        try { RegistrarPlanDirect.tree(html); } catch(java.io.IOException expected) { rejected=true; }
        check(rejected);
    }
    static String node(String parent,String id,String attrs,String title){
        return "<li fxfyqjd_id='"+parent+"'><p id=\"p"+id+"\" "+attrs+" class='title1'>"+title+"</p></li>";
    }
    public static void main(String[] args)throws Exception{
        String full="yxxf='5' yqzdxf='10' sftg='0'";
        String root=node("","R",full,"示例总览&nbsp;");
        String required=node("R","A","yqzdxf='10'","模块&#160;");
        String earned=node("R","A","sftg=\"0\" yxxf=\"5\"","\" + \"模块&nbsp;");
        String complete=node("R","A",full,"模块&#xA0;");
        for(String pair:new String[]{required+earned,earned+required,required+complete,complete+required}){
            var result=RegistrarPlanDirect.tree(root+pair);
            check(result.modules().length()==1);
            JSONObject row=result.modules().getJSONObject(0);
            check(row.getDouble("earned")==5 && row.getDouble("required")==10 && !row.getBoolean("passed"));
            check(row.getString("title").equals("模块"));
        }
        rejects(root+required);
        rejects(root+required+complete.replace("yqzdxf='10'","yqzdxf='11'"));
        rejects(root+earned+complete.replace("yxxf='5'","yxxf='6'"));
        rejects(root+earned+complete.replace("sftg='0'","sftg='1'"));
        rejects(root+required+complete.replace("模块","不同模块"));
        rejects(root+required+complete.replace("fxfyqjd_id='R'","fxfyqjd_id='OTHER'"));
        String attrs="sftg=\"0\" yqzdxf=\"10\" yxxf=\"5\"";
        check(RegistrarPlanDirect.tree(root+node("R","B",attrs,"' + '子' + '模块&nbsp;")).leaves().get(0).name().equals("子模块"));
        check(RegistrarPlanDirect.tree(root+node("R","C",attrs,"直接标题\u00a0")).leaves().get(0).name().equals("直接标题"));
        check(RegistrarPlanDirect.tree(root+node("R","D",attrs,"\\\" + \\\"转义标题&nbsp;")).leaves().get(0).name().equals("转义标题"));
        rejects(root+node("R","D",attrs,"\"+dynamic+\"&nbsp;"));
        String dynamicMirror=node("R","A","yqzdxf='10'","\"+dynamicTitle+\"&nbsp;");
        check(RegistrarPlanDirect.tree(root+dynamicMirror+complete).modules().getJSONObject(0).getDouble("earned")==5);
        check(RegistrarPlanDirect.tree(root+complete+dynamicMirror).modules().getJSONObject(0).getString("title").equals("模块"));
        rejects(root+dynamicMirror);
        rejects(root+complete+dynamicMirror.replace("yqzdxf='10'","yqzdxf='11'"));
        rejects(root+complete+dynamicMirror.replace("fxfyqjd_id='R'","fxfyqjd_id='OTHER'"));
        String fullDynamic=node("R","A",full,"\"+dynamicTitle+\"&nbsp;");
        check(RegistrarPlanDirect.tree(root+fullDynamic+complete).modules().getJSONObject(0).getString("title").equals("模块"));
        check(RegistrarPlanDirect.tree(root+complete+fullDynamic).modules().getJSONObject(0).getDouble("earned")==5);
        String markupMirror=node("R","A",full,"<span>标题</span>&nbsp;");
        check(RegistrarPlanDirect.tree(root+markupMirror+complete).modules().getJSONObject(0).getString("title").equals("模块"));
        rejects(root+markupMirror);
        rejects(root+markupMirror.replace("yxxf='5'","yxxf='7'")+complete);
        rejects(root+fullDynamic);
        rejects(root+fullDynamic.replace("yxxf='5'","yxxf='6'")+complete);
        rejects(root+fullDynamic.replace("sftg='0'","sftg='1'")+complete);
        rejects(root+fullDynamic.replace("fxfyqjd_id='R'","fxfyqjd_id='OTHER'")+complete);
        String emptyAttrs="yxxf='' yqzdxf='' sftg=''";
        String emptyLegacy=node("R","A",emptyAttrs,"旧版忽略的空模板&nbsp;");
        String emptyDynamic=node("R","A",emptyAttrs,"\"+dynamicTitle+\"&nbsp;");
        for(String twin:new String[]{emptyLegacy+complete,complete+emptyLegacy,emptyDynamic+complete,complete+emptyDynamic}){
            check(RegistrarPlanDirect.tree(root+twin).modules().getJSONObject(0).getDouble("earned")==5);
        }
        rejects(root+complete+emptyLegacy.replace("fxfyqjd_id='R'","fxfyqjd_id='OTHER'"));
        rejects(root+emptyDynamic);
        String legacyRoot="<li fxfyqjd_id=''><p class='title1' id='pR' yxxf='5' yqzdxf='10' sftg='0'>\"+\"总览&nbsp;</p></li>";
        String legacyChild="<li fxfyqjd_id='R'><p class='title1' id='pA' yxxf='5' yqzdxf='10' sftg='0'>\"+\"模块&nbsp;</p></li>";
        String decoration="<p class='title1'>装饰标题</p>";
        String scriptTemplate="<li fxfyqjd_id='R'><p class='title1' id='p\"+data[i].xfyqjd_id+\"' yxxf='5' yqzdxf='10' sftg='0'>\"+data[i].title+\"&nbsp;</p></li>";
        String repeatedInSameItem=legacyChild.replace("</li>",legacyChild.substring(legacyChild.indexOf("<p"),legacyChild.lastIndexOf("</li>"))+"</li>");
        check(!RegistrarPlanDirect.syncTree(legacyRoot+legacyChild+decoration).partial());
        check(!RegistrarPlanDirect.syncTree(legacyRoot+scriptTemplate+legacyChild).partial());
        check(!RegistrarPlanDirect.syncTree(legacyRoot+repeatedInSameItem).partial());
        String conflict=repeatedInSameItem.replaceFirst("yxxf='5'","yxxf='7'");
        boolean rejectedConflict=false;try{RegistrarPlanDirect.syncTree(legacyRoot+conflict);}catch(java.io.IOException expected){rejectedConflict=true;}check(rejectedConflict);
        String extra="<li fxfyqjd_id='R'><p class='title1' id='literal-invalid-id' yxxf='5' yqzdxf='10' sftg='0'>未知&nbsp;</p></li>";
        // Noncanonical decorative renderers do not replace the exact old authoritative tree.
        check(!RegistrarPlanDirect.syncTree(legacyRoot+legacyChild+extra).partial());
        String alternative="<li fxfyqjd_id='R'><p id=\"pA\" class='title1' yxxf='0' yqzdxf='20' sftg='0'>备用渲染&nbsp;</p></li>";
        check(RegistrarPlanDirect.syncTree(legacyRoot+legacyChild+alternative).modules().getJSONObject(0).getDouble("earned")==5);
        check(RegistrarDirect.safeDiagnostic("P-plan_nodes/plan_conflict").equals("P-plan_nodes/plan_conflict"));
        try{RegistrarPlanDirect.syncTree(root+node("R","D",attrs,"\"+dynamic+\"&nbsp;"));throw new AssertionError("expected diagnostic");}
        catch(java.io.IOException expected){check(RegistrarDirect.diagnosticCode(expected).equals("P-plan_nodes/plan_title"));}
        try{RegistrarPlanDirect.tree(root+node("R","D",attrs,"\"+dynamic+\"&nbsp;"));throw new AssertionError("expected diagnostic");}
        catch(java.io.IOException expected){check(RegistrarDirect.diagnosticCode(expected).equals("plan_title"));}
        try{RegistrarDirect.scheduleWithFallback(()->{throw new java.io.IOException("wrong timetable semester");},()->{throw new java.io.IOException("unknown timetable slot");});throw new AssertionError("expected diagnostic");}
        catch(java.io.IOException expected){check(RegistrarDirect.diagnosticCode(expected).equals("S-term_shape/schedule_shape"));check(RegistrarDirect.failureLabel(RegistrarDirect.diagnosticCode(expected)).equals("教务返回格式未兼容"));}
        check(RegistrarDirect.safeDiagnostic("S-term_shape/schedule_shape").equals("S-term_shape/schedule_shape"));
        check(RegistrarDirect.safeDiagnostic("S-private_data/unknown").equals("io_other"));
        check(RegistrarDirect.safeDiagnostic("sensitive arbitrary data").equals("io_other"));
        System.out.println("Registrar plan compatibility: "+count+" checks passed");
    }
}
