package com.example.core.completion;

import org.junit.Test;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;

public class AndroidResourceCompletionTest {
    @Test public void projectAndSdkCompletion() throws Exception { verify(); }

    // May also be run from a plain JVM without an Android runtime.
    public static void main(String[] args) throws Exception { verify(); }

    private static void verify() throws Exception {
        File tmp = Files.createTempDirectory("resource-index-test").toFile();
        try {
            File project = new File(tmp,"project");
            File sdk = new File(tmp,"sdk");
            write(project,"app/build.gradle.kts","android { namespace = \"sample.app\" }");
            write(project,"app/src/main/res/layout/main.xml","<TextView android:id=\"@+id/title\"/>");
            write(project,"app/src/main/res/drawable/logo.9.png","");
            write(project,"app/src/main/res/values/strings.xml","<resources><string name=\"hello\">Hello</string><style name=\"App.Theme\"/><declare-styleable name=\"FancyView\"><attr name=\"mode\" format=\"enum\"><enum name=\"fancy\" value=\"0\"/></attr></declare-styleable><item type=\"id\" name=\"extra\"/></resources>");
            write(project,"app/src/main/res/values-fa/strings.xml","<resources><string name=\"hello\">Hola</string></resources>");
            write(sdk,"platforms/android-36/data/res/values/attrs.xml","<resources><declare-styleable name=\"View\"><attr name=\"visibility\"><enum name=\"visible\" value=\"0\"/></attr></declare-styleable><declare-styleable name=\"TextView\"><attr name=\"text\" format=\"string|reference\"/><attr name=\"singleLine\" format=\"boolean\"/></declare-styleable><declare-styleable name=\"LinearLayout\"><attr name=\"orientation\"><enum name=\"vertical\" value=\"1\"/><enum name=\"horizontal\" value=\"0\"/></attr></declare-styleable><declare-styleable name=\"LinearLayout_Layout\"><attr name=\"layout_weight\" format=\"float\"/></declare-styleable></resources>");
            write(sdk,"platforms/android-36/data/res/values/attrs_manifest.xml","<resources><declare-styleable name=\"AndroidManifestActivity\"><attr name=\"exported\" format=\"boolean\"/></declare-styleable></resources>");
            write(sdk,"platforms/android-36/data/res/values/public.xml","<resources><public type=\"attr\" name=\"text\"/><public type=\"attr\" name=\"singleLine\"/><public type=\"attr\" name=\"visibility\"/><public type=\"attr\" name=\"orientation\"/><public type=\"attr\" name=\"layout_weight\"/><public type=\"attr\" name=\"exported\"/><public type=\"id\" name=\"content\"/></resources>");
            AndroidResourceIndex index = new AndroidResourceIndex(sdk);
            AndroidResourceCompletion completion = new AndroidResourceCompletion();
            AndroidResourceIndex.Snapshot snap = index.snapshot(project,Collections.emptyMap(),"");
            Set<String> categories = labels(completion.suggestJava(snap,"","R",""));
            require(categories.containsAll(Arrays.asList("id","layout","style","styleable","string","drawable","attr")), "R categories");
            require(labels(completion.suggestJava(snap,"","R.id","")).containsAll(Arrays.asList("title","extra")), "resource IDs");
            require(labels(completion.suggestJava(snap,"","sample.app.R.style","")).contains("App_Theme"), "style Java spelling");
            require(labels(completion.suggestJava(snap,"","R.drawable","")).contains("logo"), "nine patch name");
            require(labels(completion.suggestJava(snap,"","R.styleable","")).contains("FancyView_mode"), "styleable index");
            require(labels(completion.suggestJava(snap,"import android.R;","R.id","")).contains("content"), "framework import");
            require(completion.suggestJava(snap,"import external.R;","R.id","") == null, "foreign R falls back");
            require("sample.app.R".equals(completion.suggestResourceClass(snap,"package sample.other;").getRequiredImportFqcn()), "auto import");
            require(labels(completion.suggestJava(snap,"","R.string","")).size()==1, "qualified resource duplicates");

            String layout = "app/src/main/res/layout/main.xml";
            require(xml(completion,snap,layout,"<TextView android:te").contains("android:text"), "widget attr");
            require(!xml(completion,snap,layout,"<TextView android:or").contains("android:orientation"), "irrelevant widget attr");
            require(xml(completion,snap,layout,"<LinearLayout><TextView android:layout_w").contains("android:layout_weight"), "parent layout attr");
            require(xml(completion,snap,layout,"<LinearLayout android:orientation=\"v").contains("vertical"), "enum value");
            require(xml(completion,snap,layout,"<TextView android:singleLine=\"t").contains("true"), "boolean value");
            require(xml(completion,snap,layout,"<TextView android:text=\"@string/he").contains("@string/hello"), "reference value");
            require(xml(completion,snap,layout,"<FancyView app:mode=\"f").contains("fancy"), "project custom attr");
            require(xml(completion,snap,layout,"<TextView xmlns:a=\"http://schemas.android.com/apk/res/android\" a:te").contains("a:text"), "namespace aliases");
            require(xml(completion,snap,layout,"<LinearLayout><TextView/></").contains("LinearLayout"), "closing tag");
            require(xml(completion,snap,"app/src/main/AndroidManifest.xml","<manifest><application><activity android:ex").contains("android:exported"), "manifest attr");
            require(xml(completion,snap,"app/src/main/res/values/attrs.xml","<resources><declare-styleable><").contains("attr"), "values tag context");
            String text="<TextView android:text=\"@string/he";
            AndroidResourceCompletion.XmlContext ctx=completion.xmlContext(text,text.length());
            require(text.substring(ctx.start).equals("@string/he"), "replace full reference token");
            require(completion.xmlContext("<!-- <TextView",14)==null,"no completion in comments");

            Map<String,String> edits = new HashMap<>();
            edits.put(layout,"<TextView android:id=\"@+id/new_title\"");
            snap = index.snapshot(project,edits,"");
            Set<String> ids = labels(completion.suggestJava(snap,"","R.id",""));
            require(ids.contains("new_title") && !ids.contains("title"),"unsaved replacement");
            Files.delete(new File(project,layout).toPath());
            snap = index.snapshot(project,Collections.emptyMap(),"");
            require(!labels(completion.suggestJava(snap,"","R.id","")).contains("title"),"deleted resource");
            File other = new File(tmp,"other");
            write(other,"app/src/main/res/layout/other.xml","<View android:id=\"@+id/other\"/>");
            snap = index.snapshot(other,Collections.emptyMap(),"sample.other");
            require(labels(completion.suggestJava(snap,"","R.id","")).equals(Collections.singleton("other")),"project isolation");
        } finally { delete(tmp); }
    }

    private static Set<String> xml(AndroidResourceCompletion c,AndroidResourceIndex.Snapshot s,String path,String text) {
        return labels(c.suggestXml(s,path,text,text.length(),true));
    }
    private static Set<String> labels(List<CompletionCandidate> candidates) {
        return candidates.stream().map(CompletionCandidate::getLabel).collect(Collectors.toSet());
    }
    private static void require(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void write(File root,String path,String content) throws Exception {
        File f = new File(root,path);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(),content.getBytes(StandardCharsets.UTF_8));
    }
    private static void delete(File file) {
        File[] children=file.listFiles();
        if (children!=null) for(File child:children) delete(child);
        file.delete();
    }
}
