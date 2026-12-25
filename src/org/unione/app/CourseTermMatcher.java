package org.unione.app;

import java.text.Normalizer;
import java.util.*;

/** Conservative term matching. Labels are compared exactly after width, whitespace and bracket normalization. */
final class CourseTermMatcher {
    record Course(String id,String title,AcademicTerm explicitTerm){}
    enum Decision { EXPLICIT_CURRENT, EXPLICIT_OTHER, CURRENT_MATCH, HISTORICAL_MATCH, UNMATCHED,
        AMBIGUOUS, INCOMPLETE_ROSTER, NEED_REGISTRAR, MANUAL_ACCEPT, MANUAL_IGNORE }
    static String name(String raw){
        if(raw==null)return "";
        StringBuilder out=new StringBuilder();
        raw.codePoints().forEach(cp->{
            if(Character.isWhitespace(cp)||Character.isSpaceChar(cp))return;
            if(cp>=0xff01&&cp<=0xff5e)cp-=0xfee0;
            if(cp==0x3010)cp='[';else if(cp==0x3011)cp=']';
            out.appendCodePoint(cp);
        });
        String n=Normalizer.normalize(out.toString(), Normalizer.Form.NFC);
        // Only remove an explicit, wholly bracketed official semester label.
        // Course-number suffixes such as (1)/(2) and ordinary names stay exact.
        String label="(?:[0-9]{4}|[0-9]{2})[-—–/](?:[0-9]{4}|[0-9]{2})(?:[-—–/][12]|(?:学年)?第?[一二12]学期)";
        java.util.regex.Matcher suffix=java.util.regex.Pattern.compile("^(.+?)[\\(\\[]("+label+")[\\)\\]]$").matcher(n);
        if(suffix.matches()&&AcademicTerm.identify(suffix.group(2))!=null)return suffix.group(1);
        java.util.regex.Matcher prefix=java.util.regex.Pattern.compile("^[\\(\\[]("+label+")[\\)\\]](.+)$").matcher(n);
        if(prefix.matches()&&AcademicTerm.identify(prefix.group(1))!=null)return prefix.group(2);
        return n;
    }
    static Set<String> names(Collection<String> raw){
        Set<String> set=new HashSet<>();if(raw!=null)for(String value:raw){String n=name(value);if(!n.isEmpty())set.add(n);}return set;
    }
    static boolean sync(Decision d){return d==Decision.EXPLICIT_CURRENT||d==Decision.CURRENT_MATCH||d==Decision.MANUAL_ACCEPT;}
    static Map<String,Decision> classify(Collection<Course> courses,AcademicTerm current,Collection<String> currentNames,
            Collection<String> knownNames,Collection<String> accepted,Collection<String> ignored,boolean platformListComplete){
        Set<String> roster=names(currentNames),known=names(knownNames);
        Set<String> yes=accepted==null?Set.of():new HashSet<>(accepted),no=ignored==null?Set.of():new HashSet<>(ignored);
        Map<String,Set<String>> byName=new HashMap<>();
        for(Course c:courses)if(c.explicitTerm==null||c.explicitTerm.equals(current))byName.computeIfAbsent(name(c.title),k->new HashSet<>()).add(c.id);
        Map<String,Decision> result=new LinkedHashMap<>();
        for(Course c:courses){
            String n=name(c.title);Decision decision;
            if(!roster.isEmpty()&&!roster.contains(n))decision=known.contains(n)?Decision.HISTORICAL_MATCH:Decision.UNMATCHED;
            else if(c.explicitTerm!=null)decision=c.explicitTerm.equals(current)?Decision.EXPLICIT_CURRENT:Decision.EXPLICIT_OTHER;
            else if(roster.isEmpty()){
                decision=yes.contains(c.id)&&!no.contains(c.id)?Decision.MANUAL_ACCEPT:no.contains(c.id)?Decision.MANUAL_IGNORE:Decision.NEED_REGISTRAR;
            }else if(!roster.contains(n))decision=known.contains(n)?Decision.HISTORICAL_MATCH:Decision.UNMATCHED;
            else if(byName.getOrDefault(n,Set.of()).size()>1)decision=Decision.AMBIGUOUS;
            else if(!platformListComplete)decision=Decision.INCOMPLETE_ROSTER;
            else decision=Decision.CURRENT_MATCH;
            result.put(c.id,decision);
        }
        return result;
    }
}
