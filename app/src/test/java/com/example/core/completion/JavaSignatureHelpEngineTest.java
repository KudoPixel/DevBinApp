package com.example.core.completion;

import com.example.core.analyzer.JavaCodeAnalyzer;
import org.junit.Test;
import java.util.*;
import java.io.InputStream;

public class JavaSignatureHelpEngineTest {
    private final JavaSignatureHelpEngine engine = new JavaSignatureHelpEngine();

    @Test public void tracksCallsAndActualSignatures() throws Exception {
        verify();
    }

    public static void main(String[] args) throws Exception {
        new JavaSignatureHelpEngineTest().verify();
    }

    private void verify() throws Exception {
        call("fn(", "fn", 0);
        call("fn(a, ", "fn", 1);
        call("fn(a, nested(1, ", "nested", 1);
        call("fn(a, nested(1, 2), ", "fn", 2);
        call("fn(\"a,b\", /* , */ ", "fn", 1);
        call("fn(new int[]{1,2}, array[2], ", "fn", 2);
        call("fn(new HashMap<String,Integer>(), ", "fn", 1);
        call("fn(a < b, ", "fn", 1);
        call("if (fn(", "fn", 0);
        require(engine.findCall("fn(a);",6)==null,"closed call");
        require(engine.findCall("// fn(",6)==null,"comment");
        require(engine.findCall("if (",4)==null,"control condition");
        JavaSignatureHelpEngine.Call call = engine.findCall("method(1, ",10);
        List<CompletionCandidate> candidates = Arrays.asList(
                method("method", "method(int a)"),
                method("method", "method(int a, Map<String, Integer> values)"),
                method("method", "method(int, String...)"),
                method("method", "method(int, Map<String, Integer>)"));
        JavaSignatureHelpEngine.Help help = engine.fromCandidates(call,candidates);
        require(help.signatures.size()==3,"overload and duplicate handling");
        require(help.preferredIndex==1,"select compatible overload");
        require(help.signatures.get(1).parameters.get(1).equals("Map<String, Integer> values"),"generic name");
        require(help.signatures.get(2).highlightedParameter(5)==1,"varargs highlight");

        JavaCompletionEngine completion = new JavaCompletionEngine();
        String source = "class Sample {\n void fn(int count, String label) {}\n void run() {\n fn(1, ";
        help = completion.signatureHelp(source,source.length(),new JavaCodeAnalyzer().analyze(source).getSymbols(),null,Collections.emptySet());
        require(help!=null && help.signatures.get(0).parameters.equals(Arrays.asList("int count","String label")),
                "source method signature");
        source = "class Sample { void run() { Math.max(1, ";
        help = completion.signatureHelp(source,source.length(),new JavaCodeAnalyzer().analyze(source).getSymbols(),null,Collections.emptySet());
        require(help!=null && help.signatures.size()>=4,"real equal-arity reflection overloads");

        try (InputStream in = Fixture.class.getResourceAsStream("JavaSignatureHelpEngineTest$Fixture.class")) {
            BytecodeClassFileExtractor.ExtractedClassInfo info = new BytecodeClassFileExtractor().parseClassStream(in);
            BytecodeClassFileExtractor.ExtractedMember m = info.members.stream()
                    .filter(member -> member.name.equals("call")).findFirst().orElseThrow(AssertionError::new);
            require(m.isVarArgs && m.parameterTypes.size()==2,"bytecode varargs");
            // The Android build may omit MethodParameters; names are present when emitted by -parameters.
            if (!m.parameterNames.isEmpty()) require(m.parameterNames.equals(Arrays.asList("count","labels")),"bytecode parameter names");
        }
    }

    public static class Fixture {
        public void call(int count, String... labels) {}
    }

    private void call(String source, String name, int active) {
        JavaSignatureHelpEngine.Call call = engine.findCall(source,source.length());
        require(call!=null && call.name.equals(name) && call.activeParameter==active, "call: "+source);
    }
    private static CompletionCandidate method(String label,String detail) {
        return new CompletionCandidate(label,label+"()",detail,"void",SuggestionKind.METHOD,1,100);
    }
    private static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }
}
