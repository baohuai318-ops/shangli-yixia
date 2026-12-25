package org.unione.app;

import java.time.Instant;
import java.util.*;

final class SyncState {
    enum Source { CHAOXING, USST }
    enum Outcome { COMPLETE, PARTIAL, FAILED, SIGN_IN_REQUIRED }
    enum Submission { SUBMITTED, NOT_SUBMITTED, UNKNOWN }
    static Submission classify(String raw){
        String status=raw==null?"":raw.trim().replaceAll("\\s+"," ").toLowerCase(java.util.Locale.ROOT);
        return switch(status){
            case "已交","已提交","已交付","待批阅","已批阅","已完成","submitted","to be reviewed","reviewed","completed","to be marked" -> Submission.SUBMITTED;
            case "未交","未提交","待提交","未完成","not submitted","unsubmitted","to be submitted" -> Submission.NOT_SUBMITTED;
            default -> Submission.UNKNOWN;
        };
    }

    record Item(String id, String course, String title, Instant deadline, String originalStatus,
                Submission submission, String officialUrl, boolean notice, String term, String detailUrl, boolean deadlineEstimated, boolean deadlineRetained, boolean readOnly) {
        Item(String id,String course,String title,Instant deadline,String originalStatus,Submission submission,String officialUrl,boolean notice,String term,String detailUrl,boolean deadlineEstimated,boolean deadlineRetained){this(id,course,title,deadline,originalStatus,submission,officialUrl,notice,term,detailUrl,deadlineEstimated,deadlineRetained,false);}
        Item(String id,String course,String title,Instant deadline,String originalStatus,Submission submission,String officialUrl,boolean notice,String term,String detailUrl){this(id,course,title,deadline,originalStatus,submission,officialUrl,notice,term,detailUrl,false,false);}
        Item(String id,String course,String title,Instant deadline,String originalStatus,Submission submission,String officialUrl,boolean notice,String term){
            this(id,course,title,deadline,originalStatus,submission,officialUrl,notice,term,"");
        }
        Item(String id, String course, String title, Instant deadline, String originalStatus,
             Submission submission, String officialUrl, boolean notice) {
            this(id, course, title, deadline, originalStatus, submission, officialUrl, notice, "");
        }
        Item {
            if (id == null || id.isBlank() || course == null || course.isBlank()
                    || title == null || title.isBlank()) {
                throw new IllegalArgumentException("Identity, course and title are required");
            }
            Objects.requireNonNull(submission);
        }
    }

    record Result(Outcome outcome, List<Item> items, boolean explicitEmpty, String detail) {
        Result {
            Objects.requireNonNull(outcome);
            items = List.copyOf(items);
        }
    }

    record Snapshot(List<Item> items, Outcome outcome, Instant lastComplete, String detail) {
        Snapshot {
            items = List.copyOf(items);
        }

        Snapshot apply(Result result, Instant now) {
            if (result.outcome() == Outcome.COMPLETE) {
                if (result.items().isEmpty() && !result.explicitEmpty()) {
                    return new Snapshot(items, Outcome.FAILED, lastComplete, "平台未确认任务列表为空");
                }
                if (result.explicitEmpty() && !result.items().isEmpty()) {
                    return new Snapshot(items, Outcome.FAILED, lastComplete, "平台返回的任务状态不一致");
                }
                return new Snapshot(merge(List.of(), result.items()), Outcome.COMPLETE, now, result.detail());
            }
            if (result.outcome() == Outcome.PARTIAL) {
                return new Snapshot(merge(items, result.items()), Outcome.PARTIAL, lastComplete, result.detail());
            }
            return new Snapshot(items, result.outcome(), lastComplete, result.detail());
        }

        private static List<Item> merge(List<Item> previous, List<Item> updates) {
            Map<String, Item> byId = new LinkedHashMap<>();
            previous.forEach(item -> byId.put(item.id(), item));
            updates.forEach(item -> byId.put(item.id(), item));
            return List.copyOf(byId.values());
        }
    }

    private final Map<Source, Snapshot> snapshots = new EnumMap<>(Source.class);

    Snapshot get(Source source) {
        return snapshots.getOrDefault(source, new Snapshot(List.of(), null, null, null));
    }

    void update(Source source, Result result, Instant now) {
        Snapshot prior=get(source);if(source==Source.CHAOXING)result=new Result(result.outcome(),preserveDeadline(prior.items(),result.items()),result.explicitEmpty(),result.detail());snapshots.put(source, prior.apply(result, now));
    }

    void updateWork(Source source,Result result,Instant now){
        Snapshot previous=get(source);
        if(result.outcome()==Outcome.COMPLETE&&(!result.items().isEmpty()||result.explicitEmpty())){
            ArrayList<Item> rows=new ArrayList<>();
            for(Item item:previous.items())if(item.notice())rows.add(item);
            rows.addAll(source==Source.CHAOXING?preserveDeadline(previous.items(),result.items()):result.items());
            snapshots.put(source,new Snapshot(rows,Outcome.COMPLETE,previous.lastComplete(),result.detail()));
        }else update(source,result,now);
    }
    void mergeCourseWork(Source source,String courseUrl,List<Item> observations,boolean complete){
        Snapshot previous=get(source);Map<String,Item> map=new LinkedHashMap<>();
        for(Item item:previous.items())if(item.notice()||!complete||!courseUrl.equals(item.officialUrl()))map.put(item.id(),item);
        for(Item item:source==Source.CHAOXING?preserveDeadline(previous.items(),observations):observations)map.put(item.id(),item);
        snapshots.put(source,new Snapshot(new ArrayList<>(map.values()),previous.outcome()==null?Outcome.PARTIAL:previous.outcome(),previous.lastComplete(),previous.detail()));
    }
    /** A missing or rounded new CX date must not erase previously verified data.
     * The retained qualifier prevents an old date from masquerading as a fresh one. */
    static List<Item> preserveDeadline(List<Item> previous,List<Item> current){
        Map<String,Item> old=new HashMap<>();for(Item i:previous)old.put(i.id(),i);ArrayList<Item> merged=new ArrayList<>();
        for(Item now:current){Item before=old.get(now.id());if(before==null||now.notice()||before.notice()||!now.course().equals(before.course())||!now.title().equals(before.title())||!Objects.equals(now.term(),before.term())||before.deadline()==null){merged.add(now);continue;}
            boolean retain=now.deadline()==null;boolean sameEstimate=now.deadlineEstimated()&&!before.deadlineEstimated()&&!before.deadlineRetained()&&now.deadline()!=null&&Math.abs(java.time.Duration.between(now.deadline(),before.deadline()).toSeconds())<=120;
            if(retain||sameEstimate)merged.add(new Item(now.id(),now.course(),now.title(),before.deadline(),now.originalStatus(),now.submission(),now.officialUrl(),now.notice(),now.term(),(now.detailUrl()==null||now.detailUrl().isBlank())?before.detailUrl():now.detailUrl(),before.deadlineEstimated(),retain,now.readOnly()));else merged.add(now);
        }return merged;
    }
    void mergeNotices(Source source,String category,List<Item> observed,boolean complete){
        Snapshot previous=get(source);Map<String,Item> rows=new LinkedHashMap<>();
        for(Item item:previous.items())if(!complete||!item.notice()||!item.id().startsWith(category+"/notice/"))rows.put(item.id(),item);
        for(Item item:observed)rows.put(item.id(),item);
        snapshots.put(source,new Snapshot(new ArrayList<>(rows.values()),previous.outcome()==null?Outcome.PARTIAL:previous.outcome(),previous.lastComplete(),previous.detail()));
    }
    boolean updateOne(Source source,String identity,String original,Submission status){
        Snapshot previous=get(source);ArrayList<Item> rows=new ArrayList<>();boolean changed=false;
        for(Item item:previous.items()){
            if(!item.notice()&&item.id().equals(identity)){
                rows.add(new Item(item.id(),item.course(),item.title(),item.deadline(),original,status,item.officialUrl(),false,item.term(),item.detailUrl(),item.deadlineEstimated(),item.deadlineRetained(),item.readOnly()));changed=true;
            }else rows.add(item);
        }
        if(changed)snapshots.put(source,new Snapshot(rows,previous.outcome(),previous.lastComplete(),previous.detail()));
        return changed;
    }
    void restore(Source source, Snapshot snapshot) {
        snapshots.put(source, snapshot);
    }

    void clear(Source source) {
        snapshots.remove(source);
    }
}



