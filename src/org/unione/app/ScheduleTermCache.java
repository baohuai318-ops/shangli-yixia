package org.unione.app;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ArrayList;
import java.util.TreeSet;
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
    /** One list for manual full sync and the local term chooser. */
    static List<AcademicTerm> availableTerms(AcademicTerm current,JSONObject cache){
        LinkedHashSet<AcademicTerm> terms=new LinkedHashSet<>();
        terms.add(current);
        terms.add(TeachingCalendar.next(current));
        AcademicTerm previous=TeachingCalendar.previous(current);
        terms.add(previous);terms.add(TeachingCalendar.previous(previous));
        if(cache!=null){
            JSONArray rows=cache.optJSONArray("schedule");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);if(row==null)continue;
                AcademicTerm known=term(row);if(known!=null)terms.add(known);
            }
            JSONObject states=cache.optJSONObject("schedule-states");
            if(states!=null)states.keys().forEachRemaining(key->{AcademicTerm known=AcademicTerm.identify(key);if(known!=null&&known.key().equals(key))terms.add(known);});
        }
        return List.copyOf(terms);
    }
    static LinkedHashMap<String,AcademicTerm> syncTargets(AcademicTerm current,AcademicTerm selected,boolean details,JSONObject cache){
        LinkedHashMap<String,AcademicTerm> targets=new LinkedHashMap<>();
        if(selected!=null){targets.put("schedule",selected);return targets;}
        if(details)return targets;
        targets.put("schedule",current);
        for(AcademicTerm term:availableTerms(current,cache))
            if(!term.equals(current))targets.put("schedule@"+term.key(),term);
        return targets;
    }
    private static String key(JSONObject row)throws JSONException{
        AcademicTerm parsed=term(row);
        String code=row.optString("code"),name=row.getString("name");
        return (code.isBlank()?name:code)+"/"+(parsed==null?row.optString("term"):parsed.key())+"/"+row.optString("meeting")+"/"+row.optString("room");
    }
    private static String courseIdentity(JSONObject row){String code=row.optString("code");return code.isBlank()?"name:"+row.optString("name"):"code:"+code;}
    private static boolean pending(JSONObject row){return "待排课".equals(row.optString("meeting"));}
    private static boolean sameSlot(JSONObject a,JSONObject b){
        String code=a.optString("code"),name=a.optString("name");
        if(code.isBlank()||!code.equals(b.optString("code"))||name.isBlank()||!name.equals(b.optString("name"))||!java.util.Objects.equals(term(a),term(b)))return false;
        for(String field:List.of("courseId","classId")){
            String left=a.optString(field),right=b.optString(field);
            if(!left.isBlank()&&!right.isBlank()&&!left.equals(right))return false;
        }
        String am=a.optString("meeting"),bm=b.optString("meeting");
        Agenda.Slot as=Agenda.parse(am),bs=Agenda.parse(bm);
        return as!=null&&as.equals(bs)&&am.length()>=2&&bm.length()>=2&&am.substring(0,2).equals(bm.substring(0,2));
    }
    private static TreeSet<Integer> verifiedWeeks(JSONObject row){
        TreeSet<Integer> weeks=new TreeSet<>();
        String meeting=row.optString("meeting");int end=meeting.indexOf('节');
        if(end<0||!Agenda.validWeeks(meeting.substring(end+1).trim()))return weeks;
        for(int i=1;i<=30;i++)if(Agenda.occurs(meeting,i))weeks.add(i);
        return weeks;
    }
    private static JSONObject restrictWeeks(JSONObject row,Set<Integer> remaining)throws JSONException{
        String meeting=row.optString("meeting");int end=meeting.indexOf('节');
        StringBuilder label=new StringBuilder();int start=-1,last=-1;
        for(int i:new TreeSet<>(remaining)){
            if(start<0){start=last=i;continue;}
            if(i==last+1){last=i;continue;}
            if(label.length()>0)label.append(',');
            label.append(start);if(last!=start)label.append('-').append(last);label.append('周');
            start=last=i;
        }
        if(start>0){if(label.length()>0)label.append(',');label.append(start);if(last!=start)label.append('-').append(last);label.append('周');}
        return new JSONObject(row.toString()).put("meeting",meeting.substring(0,end+1)+" "+label);
    }
    // On a partial refresh, a new verified room supersedes only the exact
    // matching course/slot/weeks. Preserve other weeks and do not replace
    // a known room with an empty room or resolve conflicting fresh rooms by guessing.
    private static void mergePartialMeeting(LinkedHashMap<String,JSONObject> rows,JSONArray fresh,JSONObject row)throws JSONException{
        TreeSet<Integer> weeks=verifiedWeeks(row),original=new TreeSet<>(weeks);
        if(weeks.isEmpty()){rows.putIfAbsent(key(row),row);return;}
        String room=row.optString("room");
        for(int i=0;i<fresh.length();i++){
            JSONObject other=fresh.getJSONObject(i);
            if(other==row||!sameSlot(row,other))continue;
            String otherRoom=other.optString("room");
            if(!otherRoom.isBlank()&&(room.isBlank()||!room.equals(otherRoom)))weeks.removeAll(verifiedWeeks(other));
        }
        if(weeks.isEmpty())return;
        for(var entry:new ArrayList<>(rows.entrySet())){
            JSONObject old=entry.getValue();if(!sameSlot(row,old))continue;
            TreeSet<Integer> oldWeeks=verifiedWeeks(old);
            if(oldWeeks.isEmpty())continue;
            if(room.isBlank()&&!old.optString("room").isBlank()){weeks.removeAll(oldWeeks);continue;}
            if(java.util.Collections.disjoint(oldWeeks,weeks))continue;
            oldWeeks.removeAll(weeks);rows.remove(entry.getKey());
            if(!oldWeeks.isEmpty()){JSONObject remainder=restrictWeeks(old,oldWeeks);rows.put(key(remainder),remainder);}
        }
        if(!weeks.isEmpty()){
            JSONObject visible=weeks.equals(original)?row:restrictWeeks(row,weeks);
            rows.putIfAbsent(key(visible),visible);
        }
    }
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
            if(complete)rows.put(key(row),row);else if(Agenda.parse(row.optString("meeting"))!=null)mergePartialMeeting(rows,received,row);else rows.putIfAbsent(key(row),row);
        }
        JSONObject states=cache.optJSONObject("schedule-states");if(states==null)states=new JSONObject();
        states.put(requested.key(),new JSONObject().put("state",state).put("updated",now));
        cache.put("schedule",new JSONArray(rows.values())).put("schedule-states",states);
        return true;
    }
}
