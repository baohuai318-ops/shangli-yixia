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
        String qPath="/mooc-ans/mooc2/work/dowork";
        String choiceMeta="""
            {"choices":[{"letter":"A","text":"Alfa"},{"letter":"B","text":"Beta"},{"letter":"C","text":"Gamma"}],"selected":"VALUE"}
            """;
        String blanks="""
            {"ids":["answer203_1","answer203_2"],"values":[" first ","second value"]}
            """;
        var choiceValues=java.util.Map.of("201",choiceMeta.replace("VALUE","B"),"202",choiceMeta.replace("VALUE","AC"),"203",blanks);
        Files.writeString(output.resolve("choiceInspect.js"),CxSubmitScripts.inspect(t,id,h,qPath));
        Files.writeString(output.resolve("choiceFill.js"),CxSubmitScripts.fillAll(t,id,h,qPath,choiceValues,nonce));
        Files.writeString(output.resolve("choiceSubmit.js"),CxSubmitScripts.submitAll(t,id,h,qPath,choiceValues,nonce));
        Files.writeString(output.resolve("choiceWrong.js"),CxSubmitScripts.fillAll(t,id,h,qPath,java.util.Map.of("201",choiceMeta.replace("VALUE","AB"),"202",choiceValues.get("202"),"203",blanks),nonce));
        Files.writeString(output.resolve("blankWrong.js"),CxSubmitScripts.fillAll(t,id,h,qPath,java.util.Map.of("201",choiceValues.get("201"),"202",choiceValues.get("202"),"203",blanks.replace("second value"," ")),nonce));
        String uploaded="""
            {"99":[{"id":"mock-object123","name":"sample.pdf","ext":"pdf","size":"20B","encoded":"YWJjZGVmZw=="}]}
            """;
        var fileAnswer=java.util.Map.of("99","");
        Files.writeString(output.resolve("attachmentInspect.js"),CxSubmitScripts.inspect(t,id,h,qPath));
        Files.writeString(output.resolve("attachmentFill.js"),CxSubmitScripts.fillAll(t,id,h,qPath,fileAnswer,nonce,uploaded));
        Files.writeString(output.resolve("attachmentSubmit.js"),CxSubmitScripts.submitAll(t,id,h,qPath,fileAnswer,nonce,uploaded));
        Files.writeString(output.resolve("attachmentBadName.js"),CxSubmitScripts.fillAll(t,id,h,qPath,fileAnswer,nonce,uploaded.replace("sample.pdf","../sample.pdf")));
        Files.writeString(output.resolve("attachmentBadQuestion.js"),CxSubmitScripts.fillAll(t,id,h,qPath,fileAnswer,nonce,uploaded.replace("99","98")));
        Files.writeString(output.resolve("attachmentTextFill.js"),CxSubmitScripts.fillAll(t,id,h,qPath,java.util.Map.of("99","Synthetic explanation"),nonce,uploaded));
        Files.writeString(output.resolve("attachmentTextSubmit.js"),CxSubmitScripts.submitAll(t,id,h,qPath,java.util.Map.of("99","Synthetic explanation"),nonce,uploaded));
        if(!CxSubmitScripts.numericId("course-1/work/12345").equals("12345")||!CxSubmitScripts.numericId("title id").isEmpty())throw new AssertionError("identity parsing");
    }
}