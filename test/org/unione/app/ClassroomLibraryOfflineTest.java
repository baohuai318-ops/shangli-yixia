package org.unione.app;
import org.json.*;

// Local JVM, Android API stubs and org.json. No school session or live data.
public final class ClassroomLibraryOfflineTest {
    private static int checks;
    static void check(boolean ok){checks++;if(!ok)throw new AssertionError("case "+checks);}
    public static void main(String[] args)throws Exception{
        check(ClassroomLibraryActivity.buildingMatches("X　Y 101","X Y"));
        check(!ClassroomLibraryActivity.buildingMatches("Z101","XY"));
        check(!ClassroomLibraryActivity.buildingMatches("新三教101","第三教学楼"));
        JSONObject labels=new JSONObject().put("CampusName","A").put("buildName","X").put("teachType","全部");
        JSONObject row=new JSONObject().put("campus","A").put("room","X101").put("status","空闲");
        JSONObject result=new JSONObject().put("labels",labels).put("rows",new JSONArray().put(row));
        check(ClassroomLibraryActivity.coherentRows(result));
        check(ClassroomLibraryActivity.confirmedFree(row));
        check(!ClassroomLibraryActivity.confirmedFree(row.put("status","非空闲")));
        check(!ClassroomLibraryActivity.confirmedFree(row.put("status","")));
        check(!ClassroomLibraryActivity.confirmedFree(null));
        row.put("campus","B");
        check(!ClassroomLibraryActivity.coherentRows(result));
        row.put("campus","A").put("room","Y101");
        check(!ClassroomLibraryActivity.coherentRows(result));
        result.put("rows",new JSONArray());
        check(!ClassroomLibraryActivity.coherentRows(result));
        check(ClassroomLibraryActivity.coherentRows(result.put("empty","无记录")));
        check(ClassroomLibraryActivity.retryEntry(0,true,502));
        check(ClassroomLibraryActivity.retryEntry(0,true,android.webkit.WebViewClient.ERROR_TIMEOUT));
        check(!ClassroomLibraryActivity.retryEntry(1,true,502));
        check(!ClassroomLibraryActivity.retryEntry(0,false,504));
        for(int code:new int[]{401,403,429,android.webkit.WebViewClient.ERROR_FAILED_SSL_HANDSHAKE})
            check(!ClassroomLibraryActivity.retryEntry(0,true,code));
        JSONObject selection=new JSONObject().put("CampusName","a").put("buildName","x").put("floorNum","")
            .put("teachType","").put("zyjc","").put("date","2000-01-01");
        String config=selection.toString();
        row.put("room","X101").put("status","空闲");
        JSONArray rows=new JSONArray().put(row);
        String prior=rows.toString();
        result.put("rows",rows).put("empty","").put("selected",selection).put("signature","new-metadata")
              .put("page",1).put("state","table").put("redrawn",true);
        check(!ClassroomLibraryActivity.confirmedResult(result,config,prior,-1));
        result.put("networkProof",true);
        check(ClassroomLibraryActivity.confirmedResult(result,config,prior,-1));
        check(!ClassroomLibraryActivity.confirmedResult(result,config,prior,0));
        check(ClassroomLibraryActivity.confirmedResult(result,config,prior,1));
        result.put("page",0);
        check(ClassroomLibraryActivity.confirmedResult(result,config,prior,0));
        result.put("networkProof",false);
        row.put("room","X102");
        check(ClassroomLibraryActivity.confirmedResult(result,config,prior,0));
        check(!ClassroomLibraryActivity.confirmedResult(result.put("redrawn",false),config,prior,0));
        check(!ClassroomLibraryActivity.confirmedResult(result.put("redrawn",true).put("processing",true),config,prior,0));
        result.put("processing",false);
        selection.put("CampusName","b");
        check(!ClassroomLibraryActivity.confirmedResult(result,config,prior,0));
        selection.put("CampusName","a").remove("floorNum");
        check(!ClassroomLibraryActivity.confirmedResult(result,config,prior,0));
        selection.put("floorNum","");
        result.put("empty","暂无数据").put("rows",new JSONArray());
        check(!ClassroomLibraryActivity.confirmedResult(result,config,prior,-1));
        check(ClassroomLibraryActivity.confirmedResult(result.put("networkProof",true),config,prior,-1));
        check(!ClassroomLibraryActivity.confirmedResult(result.put("state","failed"),config,prior,-1));
        System.out.println("PASS "+checks+" classroom scope, retry, redraw, paging and status checks");
    }
}
