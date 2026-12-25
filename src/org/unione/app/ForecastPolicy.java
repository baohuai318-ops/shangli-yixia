package org.unione.app;

final class ForecastPolicy {
    static boolean reported(String grade,double points,String status) {
        String g=grade==null?"":java.text.Normalizer.normalize(grade,java.text.Normalizer.Form.NFKC).replaceAll("[\\s\\u00a0]+","").trim();
        boolean finalStatus=status!=null&&status.matches(".*(已通过|已修|不及格|未通过|已获得学分|已结课|已出成绩|缺考|缓考).*");
        if(finalStatus)return true;
        // Explicit no-grade values are not grades; a zero placeholder GPA must not turn them into published results.
        if(g.matches("(?i)^(--|—|–|-|未见成绩|无成绩|暂无成绩|未查询到成绩|未出成绩|待出成绩|未出分|待出分|待公布|未公布|未公布成绩|未发布|未发布成绩|待出|未录入|未录入成绩|暂无|无|null|n/a)$"))return false;
        // Numeric zero/failure and qualitative grades remain locked. A GPA-only official row may have a blank grade.
        if(Double.isFinite(points)&&points>=0)return true;
        return !g.isEmpty();
    }
    static boolean editable(AcademicTerm current,AcademicTerm course,boolean official) {
        return current!=null&&current.equals(course)&&!official;
    }
}
