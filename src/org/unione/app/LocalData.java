package org.unione.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import static org.unione.app.SyncState.*;

final class LocalData {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");
    final SharedPreferences settings;
    final SyncState sync = new SyncState();
    final Context context;

    LocalData(Context context) {
        this.context = context;
        settings = context.getSharedPreferences("platforms", Context.MODE_PRIVATE);
        for (Source source : Source.values()) {
            try {
                String saved = settings.getString(source.name(), null);
                if (saved == null) continue;
                JSONObject data = new JSONObject(saved);
                String time = data.optString("lastComplete");
                sync.restore(source, new Snapshot(readItems(data.getJSONArray("items")),
                        Outcome.valueOf(data.getString("outcome")), time.isEmpty() ? null : Instant.parse(time),
                        data.optString("detail")));
            } catch (JSONException | IllegalArgumentException ignored) {
                sync.update(source, new Result(Outcome.FAILED, List.of(), false, "无法读取上次同步记录"), Instant.now());
            }
        }
    }

    void accept(Source source) {
        AtomicFile file = new AtomicFile(new File(context.getFilesDir(),
                PlatformActivity.resultFile(source == Source.USST)));
        try {
            JSONObject data = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
            if(data.has("workRoster"))settings.edit().putString("work-roster-"+source.name()+"-"+AcademicTerm.now().key(),data.getJSONArray("workRoster").toString()).apply();
            if(source==Source.CHAOXING && data.has("pending"))settings.edit().putString("pending-"+AcademicTerm.now().key(),data.getJSONObject("pending").toString()).apply();
            Result result=new Result(Outcome.valueOf(data.getString("outcome")),readItems(data.getJSONArray("items")),data.optBoolean("empty"),data.optString("detail"));
            if(data.optBoolean("workOnly")){sync.updateWork(source,result,Instant.now());settings.edit().putLong("work-refresh-"+source.name(),System.currentTimeMillis()).apply();}
            else sync.update(source,result,Instant.now());
            if(result.outcome()==Outcome.COMPLETE){var edit=settings.edit().putLong("work-last-success-"+source.name(),System.currentTimeMillis());if(!data.optBoolean("workOnly"))edit.putLong("notice-last-success-"+source.name(),System.currentTimeMillis());edit.apply();}
        } catch (IOException | JSONException | IllegalArgumentException e) {
            error(source);
            return;
        } finally {
            file.delete();
        }
        save(source);
    }

    JSONArray workRoster(Source source){
        Map<String,JSONObject> merged=new LinkedHashMap<>();
        try{JSONArray saved=new JSONArray(settings.getString("work-roster-"+source.name()+"-"+AcademicTerm.now().key(),"[]"));
            for(int i=0;i<saved.length();i++){JSONObject row=saved.getJSONObject(i);merged.put(row.getString("url"),row);}
        }catch(Exception ignored){}
        for(Item item:sync.get(source).items()){
            if(item.notice()||item.officialUrl()==null||item.officialUrl().isBlank())continue;
            if(source==Source.CHAOXING&&!AcademicTerm.now().key().equals(item.term()))continue;
            String[] parts=item.id().split("/work/",2);if(parts.length!=2)continue;
            try{merged.putIfAbsent(item.officialUrl(),new JSONObject().put("id",parts[0]).put("course",item.course()).put("url",item.officialUrl()));}catch(JSONException ignored){}
        }
        return new JSONArray(merged.values());
    }
    void mergeCourseWork(Source source,String courseId,String course,String url,String raw,boolean complete){mergeCourseWork(source,courseId,course,url,raw,complete,null);}
    void mergeCourseWork(Source source,String courseId,String course,String url,String raw,boolean complete,String canonical){
        try{
            String updatedUrl=url;
            if(source==Source.CHAOXING&&complete&&canonical!=null){android.net.Uri u=android.net.Uri.parse(canonical);if("https".equals(u.getScheme())&&u.getHost()!=null&&u.getHost().endsWith(".chaoxing.com")&&u.getUserInfo()==null&&"/mooc2-ans/mycourse/stu".equals(u.getPath()))updatedUrl=canonical;}
            JSONArray rows=new JSONArray(raw);
            for(int n=0;n<rows.length();n++){
                JSONObject row=rows.getJSONObject(n);String title=row.getString("title");String id=row.optString("id",title);
                row.put("id",courseId+"/work/"+id).put("course",course).put("url",updatedUrl).put("notice",false);
                if(source==Source.CHAOXING)row.put("term",AcademicTerm.now().key());
            }
            List<Item> fresh=readItems(rows);
            String baseline="work-seen-"+source.name()+"-"+AcademicTerm.now().key()+"-"+courseId;
            boolean established=settings.getBoolean(baseline,false);
            Set<String> previous=new HashSet<>();for(Item item:sync.get(source).items())previous.add(item.id());
            sync.mergeCourseWork(source,url,fresh,complete);save(source);
            if(!updatedUrl.equals(url)){String rosterKey="work-roster-"+source.name()+"-"+AcademicTerm.now().key();JSONArray roster=workRoster(source);JSONArray migrated=new JSONArray();
                for(int j=0;j<roster.length();j++){JSONObject row=roster.getJSONObject(j);if(courseId.equals(row.optString("id")))continue;migrated.put(row);}
                migrated.put(new JSONObject().put("id",courseId).put("course",course).put("url",updatedUrl));settings.edit().putString(rosterKey,migrated.toString()).apply();}
            if(complete)settings.edit().putBoolean(baseline,true).putLong("work-checked-"+source.name()+"-"+courseId,System.currentTimeMillis()).apply();
            if(established)for(Item item:fresh)if(!previous.contains(item.id())&&item.submission()!=Submission.SUBMITTED&&(item.deadline()==null||item.deadline().isAfter(Instant.now()))){
                Reminders.send(context,"新作业 · "+course,item.title());
            }
        }catch(Exception ignored){}
    }
    void mergeSchoolNotices(String categoryId,String categoryLabel,String url,String raw,boolean complete){
        if(!Set.of("course-announcements","platform-announcements").contains(categoryId))return;
        try{
            JSONArray rows=new JSONArray(raw);for(int n=0;n<rows.length();n++){
                JSONObject row=rows.getJSONObject(n);String title=row.getString("title"),id=row.optString("id",title);
                row.put("id",categoryId+"/notice/"+id).put("course",row.optString("course",categoryLabel)).put("url",url).put("notice",true);
            }
            List<Item> fresh=readItems(rows);Set<String> prior=new HashSet<>();for(Item item:sync.get(Source.USST).items())prior.add(item.id());
            String baseline="notice-seen-"+categoryId;boolean established=settings.getBoolean(baseline,false);
            sync.mergeNotices(Source.USST,categoryId,fresh,complete);save(Source.USST);
            if(complete){settings.edit().putBoolean(baseline,true).putLong("notice-time-"+categoryId,System.currentTimeMillis()).apply();long course=settings.getLong("notice-time-course-announcements",0),platform=settings.getLong("notice-time-platform-announcements",0);if(course>0&&platform>0)settings.edit().putLong("notice-last-success-USST",Math.min(course,platform)).apply();}
            if(established)for(Item item:fresh)if(!prior.contains(item.id()))Reminders.send(context,"一网畅学新通知",item.title());
        }catch(Exception ignored){}
    }
    void updateOne(Source source,String identity,String original,Submission status){
        if(sync.updateOne(source,identity,original,status))save(source);
    }
    void error(Source source) {
        sync.update(source, new Result(Outcome.FAILED, List.of(), false, "本次未完成，已保留上次数据"), Instant.now());
        save(source);
    }

    void clear(Source source) {
        TaskBackgroundJob.cancel(context,source);if(source==Source.USST)GradeWatchJob.clearOnLogout(context);sync.clear(source);
        AssignmentActivity.clear(context,source);
        if(source==Source.CHAOXING) for(String k:settings.getAll().keySet())if(k.startsWith("pending-")||k.startsWith("cx-choice-"))settings.edit().remove(k).apply();
        for(String k:settings.getAll().keySet())if(k.startsWith("work-roster-"+source.name()+"-")||k.startsWith("work-seen-"+source.name()+"-")||k.startsWith("work-checked-"+source.name()+"-")||k.equals("work-refresh-"+source.name())||k.equals("work-last-success-"+source.name())||k.equals("notice-last-success-"+source.name())||source==Source.USST&&(k.startsWith("notice-seen-")||k.startsWith("notice-time-")))settings.edit().remove(k).apply();
        settings.edit().remove(source.name()).remove("linked-" + source).apply();
        new AtomicFile(new File(context.getFilesDir(), PlatformActivity.resultFile(source == Source.USST))).delete();
    }

    private void save(Source source) {
        Snapshot snapshot = sync.get(source);
        try {
            JSONArray rows = new JSONArray();
            for (Item item : snapshot.items()) {
                JSONObject row = new JSONObject();
                row.put("id", item.id());
                row.put("course", item.course());
                row.put("title", item.title());
                row.put("deadline", item.deadline());
                row.put("status", item.originalStatus());
                row.put("url", item.officialUrl());row.put("detailUrl",item.detailUrl());
                row.put("notice", item.notice());
                row.put("term", item.term());
                rows.put(row);
            }
            JSONObject cache = new JSONObject();
            cache.put("items", rows);
            cache.put("outcome", snapshot.outcome().name());
            cache.put("lastComplete", snapshot.lastComplete());
            cache.put("detail", snapshot.detail());
            settings.edit().putString(source.name(), cache.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException("Cannot serialize local tasks", e);
        }
    }

    private static List<Item> readItems(JSONArray data) throws JSONException {
        List<Item> rows = new ArrayList<>(data.length());
        for (int index = 0; index < data.length(); index++) {
            JSONObject row = data.getJSONObject(index);
            String status = row.optString("status").trim();
            Submission submission = switch (status) {
                case "已交", "已提交", "已交付", "Submitted" -> Submission.SUBMITTED;
                case "未交", "未提交", "待提交", "Not submitted", "Unsubmitted", "To be submitted" -> Submission.NOT_SUBMITTED;
                default -> Submission.UNKNOWN;
            };
            Instant deadline = null;
            String exact = row.optString("deadline");
            String date = row.optString("date");
            try {
                if (!exact.isEmpty()) deadline = Instant.parse(exact);
                else if (!date.isEmpty()) deadline = LocalDateTime.parse(date, DATE).atZone(SHANGHAI).toInstant();
            } catch (DateTimeParseException ignored) {
                // An unrecognized platform date is displayed as unknown.
            }
            rows.add(new Item(row.getString("id"), row.getString("course"), row.getString("title"),
                    deadline, status, submission, row.optString("url"), row.optBoolean("notice"), row.optString("term"),row.optString("detailUrl")));
        }
        return rows;
    }
}


