package org.unione.app;
import java.nio.file.*;
public final class CxSubmitScriptFixture {
    public static void main(String[] args)throws Exception{
        Path output=Path.of(args[0]);Files.createDirectories(output);
        String t="Synthetic homework",id="course-1/work/12345",h="mooc1.chaoxing.com",p="/mooc-ans/mooc2/work/task",qid="99",text="User supplied text <literal>",nonce="test_nonce_0123456";
        Files.writeString(output.resolve("inspect.js"),CxSubmitScripts.inspect(t,id,h,p));
        Files.writeString(output.resolve("fill.js"),CxSubmitScripts.fill(t,id,h,p,qid,text,nonce));
        Files.writeString(output.resolve("submit.js"),CxSubmitScripts.submit(t,id,h,p,qid,text,nonce));
        Files.writeString(output.resolve("confirm.js"),CxSubmitScripts.confirm(t,id,h,p,qid,text,nonce,"确认提交作业吗"));
        Files.writeString(output.resolve("status.js"),CxSubmitScripts.status(t,id,h,"/mooc2/work/list"));
        Files.writeString(output.resolve("badnonce.js"),CxSubmitScripts.submit(t,id,h,p,qid,text,"different_nonce_999"));
        var values=java.util.Map.of("100","TRUE","101","FALSE","102","Synthetic free answer");
        Files.writeString(output.resolve("multiInspect.js"),CxSubmitScripts.inspect(t,id,h,"/mooc-ans/mooc2/work/dowork"));
        Files.writeString(output.resolve("multiFill.js"),CxSubmitScripts.fillAll(t,id,h,"/mooc-ans/mooc2/work/dowork",values,nonce));
        Files.writeString(output.resolve("multiSubmit.js"),CxSubmitScripts.submitAll(t,id,h,"/mooc-ans/mooc2/work/dowork",values,nonce));
        Files.writeString(output.resolve("multiIncomplete.js"),CxSubmitScripts.fillAll(t,id,h,"/mooc-ans/mooc2/work/dowork",java.util.Map.of("100","TRUE"),nonce));
        Files.writeString(output.resolve("multiWrong.js"),CxSubmitScripts.fillAll(t,id,h,"/mooc-ans/mooc2/work/dowork",java.util.Map.of("100","TRUE","101","B","102","Synthetic free answer"),nonce));
        Files.writeString(output.resolve("providerModal.js"),CxSubmitScripts.modalProbe(t,id,h,"/mooc-ans/mooc2/work/dowork",values,nonce));
        Files.writeString(output.resolve("providerConfirm.js"),CxSubmitScripts.confirmAll(t,id,h,"/mooc-ans/mooc2/work/dowork",values,nonce));
        Files.writeString(output.resolve("providerCompletion.js"),CxSubmitScripts.completionProbe(t,id,h,"/mooc-ans/mooc2/work/dowork"));
        Files.writeString(output.resolve("imageFit.js"),CxSubmitScripts.imageFit(t,id,h,"/mooc-ans/mooc2/work/dowork","102",0));
        Files.writeString(output.resolve("imageMeasure.js"),CxSubmitScripts.imageMeasure(t,id,h,"/mooc-ans/mooc2/work/dowork","102",0));
        Files.writeString(output.resolve("imageRestore.js"),CxSubmitScripts.imageRestore(t,id,h,"/mooc-ans/mooc2/work/dowork","102",0));
        if(!CxSubmitScripts.numericId("course-1/work/12345").equals("12345")||!CxSubmitScripts.numericId("title id").isEmpty())throw new AssertionError("identity parsing");
    }
}