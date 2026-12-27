package org.unione.app;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

/** A single already-owner-verified timetable response may replace only its requested term. */
final class ScheduleTermCache {
    private ScheduleTermCache(){}
    private static AcademicTerm term(JSONObject row){
        String raw=row.optString("term").replace(" ","").replace('–','-').replace('—','-');
        return AcademicTerm.identify(raw.replaceFirst("^([0-9]{4}-[0-9]{4})([12])$","$1-$2"));
    }
    private static String key(JSONObject row)throws JSONException{
        AcademicTerm parsed=term(row);
        String code=row.optString("code"),name=row.getString("name");
        return (code.isBlank()?name:code)+"/"+(parsed==null?row.optString("term"):parsed.key())+"/"+row.optString("meeting")+"/"+row.optString("room");
    }
    private static String courseIdentity(JSONObject row){String code=row.optString("code");return code.isBlank()?"name:"+row.optString("name"):"code:"+code;}
    private static boolean pending(JSONObject row){return "待排课".equals(row.optString("meeting"));}
    static boolean apply(JSONObject cache,JSONObject capture,AcademicTerm requested,AcademicTerm current,long now)throws JSONException{
        if(requested==null||current==null||!"schedule".equals(capture.optString("kind"))||
                !requested.key().equals(capture.optString("term")))return false;
        JSONArray received=capture.optJSONArray("rows");
        if(received==null)return false;
        boolean complete=capture.optBoolean("complete"),empty=received.length()==0;
        if(empty&&(!complete||!capture.optBoolean("empty")))return false;
        for(int i=0;i<received.length();i++)if(!requested.equals(term(received.getJSONObject(i))))return false;
        boolean futureEmpty=empty&&TeachingCalendar.future(requested,current);
        String state=futureEmpty?"future-empty":empty?"empty":complete?"complete":"partial";
        JSONArray old=cache.optJSONArray("schedule");
        LinkedHashMap<String,JSONObject> rows=new LinkedHashMap<>();
        Set<String> confirmed=new HashSet<>();
        if(!complete)for(int i=0;i<received.length();i++){
            JSONObject row=received.getJSONObject(i);if(Agenda.parse(row.optString("meeting"))!=null)confirmed.add(courseIdentity(row));
        }
        if(!complete&&old!=null)for(int i=0;i<old.length();i++){JSONObject row=old.getJSONObject(i);if(requested.equals(term(row))&&Agenda.parse(row.optString("meeting"))!=null)confirmed.add(courseIdentity(row));}
        if(old!=null)for(int i=0;i<old.length();i++){
            JSONObject row=old.getJSONObject(i);
            if(!futureEmpty&&complete&&requested.equals(term(row)))continue;
            if(!complete&&requested.equals(term(row))){
                if(pending(row)&&confirmed.contains(courseIdentity(row)))continue;
            }
            rows.put(key(row),row);
        }
        for(int i=0;i<received.length();i++){
            JSONObject row=received.getJSONObject(i);
            // A partial result cannot replace known meetings with a less specific pending placeholder.
            if(!complete&&pending(row)&&confirmed.contains(courseIdentity(row)))continue;
            if(complete)rows.put(key(row),row);else rows.putIfAbsent(key(row),row);
        }
        JSONObject states=cache.optJSONObject("schedule-states");if(states==null)states=new JSONObject();
        states.put(requested.key(),new JSONObject().put("state",state).put("updated",now));
        cache.put("schedule",new JSONArray(rows.values())).put("schedule-states",states);
        return true;
    }
}
