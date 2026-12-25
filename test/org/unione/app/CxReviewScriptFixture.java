package org.unione.app;
import java.nio.file.*;
public final class CxReviewScriptFixture {
    public static void main(String[] args)throws Exception{
        Path out=Path.of(args[0]);Files.createDirectories(out);
        String title="Synthetic homework",id="course-1/work/12345",host="mooc1.chaoxing.com",path="/mooc-ans/mooc2/work/view";
        Files.writeString(out.resolve("review.js"),CxReviewScripts.inspect(title,id,host,path,"submitted","Reviewed"));
        Files.writeString(out.resolve("pending.js"),CxReviewScripts.inspect(title,id,host,path,"submitted","To be Reviewed".replace(" ","")));
        Files.writeString(out.resolve("draft.js"),CxReviewScripts.inspect(title,id,host,path,"draft","Saved Draft"));
        Files.writeString(out.resolve("unsubmitted.js"),CxReviewScripts.inspect(title,id,host,path,"not-submitted","未交"));
        Files.writeString(out.resolve("submitted.js"),CxReviewScripts.inspect(title,id,host,path,"submitted","Submitted"));
        Files.writeString(out.resolve("guide.js"),CxReviewScripts.inspect(title,id,host,"/mooc-ans/mooc2/work/task","submitted","Reviewed"));
        if(!CxReviewScripts.allowedPath(path)||CxReviewScripts.allowedPath("/untrusted"))throw new AssertionError("route");
    }
}