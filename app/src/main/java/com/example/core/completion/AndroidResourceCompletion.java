package com.example.core.completion;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Language-specific completion over one shared resource snapshot. */
public final class AndroidResourceCompletion {
    private static final int MAX = 80;
    private static final Pattern R_RECEIVER = Pattern.compile("(?:(.+)\\.)?R(?:\\.([A-Za-z_][A-Za-z0-9_]*))?");
    private static final Pattern R_IMPORT = Pattern.compile("(?m)^\\s*import\\s+([\\w.]+)\\.R\\s*;");
    private static final Pattern TAG = Pattern.compile("^/?([\\w.$:-]+)");
    private static final Pattern ATTR = Pattern.compile("([\\w.:-]+)\\s*=\\s*(['\"])([^'\"]*)$");
    private static final Pattern XMLNS = Pattern.compile("xmlns:([\\w.-]+)\\s*=\\s*['\"]([^'\"]+)['\"]");
    private static final Pattern USED_ATTR = Pattern.compile("([\\w.:-]+)\\s*=");
    private static final String ANDROID_URI = "http://schemas.android.com/apk/res/android";
    private static final String AUTO_URI = "http://schemas.android.com/apk/res-auto";

    /** null means this receiver is not a recognized resource receiver; fall back to Java. */
    public List<CompletionCandidate> suggestJava(AndroidResourceIndex.Snapshot index,
                                                   String source, String receiver, String prefix) {
        Matcher m = R_RECEIVER.matcher(receiver);
        if (!m.matches()) return null;
        String owner = m.group(1);
        if (owner == null) {
            Matcher imp = R_IMPORT.matcher(source);
            if (imp.find()) owner = imp.group(1);
        }
        if (owner == null && Pattern.compile("\\b(?:class|interface|enum|record)\\s+R\\b").matcher(source).find()) return null;
        boolean android = "android".equals(owner);
        if (owner != null && !android && !owner.equals(index.namespace)) return null;
        AndroidResourceIndex.Symbols symbols = android ? index.framework : index.project;
        String type = m.group(2);
        if (symbols.names.isEmpty()) return null;
        Set<String> names = type == null
                ? (android && !symbols.publicNames.isEmpty() ? symbols.publicNames.keySet() : symbols.names.keySet())
                : (android ? symbols.visibleNames(type) : symbols.names(type));
        Map<String, CompletionCandidate> list = new LinkedHashMap<>();
        for (String n : names) {
            String javaName = n.replace('.', '_').replace('-', '_').replace(':','_');
            add(list, javaName, javaName, (android ? "android.R" : "R") + (type == null ? "" : "." + type),
                    type == null ? SuggestionKind.CLASS_TYPE : SuggestionKind.FIELD, 0, prefix);
        }
        return finish(list);
    }

    /** Offer the generated class itself even before AAPT has emitted bytecode. */
    public CompletionCandidate suggestResourceClass(AndroidResourceIndex.Snapshot index, String source) {
        if (index.namespace.isEmpty() || index.project.names.isEmpty() || R_IMPORT.matcher(source).find()) return null;
        Matcher pkg = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(source);
        String requiredImport = pkg.find() && index.namespace.equals(pkg.group(1)) ? "" : index.namespace+".R";
        return new CompletionCandidate("R","R",index.namespace+".R (resources)","class",
                SuggestionKind.CLASS_TYPE,0,210,requiredImport);
    }

    public static final class XmlContext {
        public final int start;
        public final String prefix;
        final String tag, parent, attribute;
        final boolean tagName, closing, value;
        final String openTag;
        XmlContext(int start, String prefix, String tag, String parent, String attribute,
                   boolean tagName, boolean closing, boolean value, String openTag) {
            this.start = start; this.prefix = prefix; this.tag = tag; this.parent = parent;
            this.attribute = attribute; this.tagName = tagName; this.closing = closing;
            this.value = value; this.openTag = openTag;
        }
        public int getStart() { return start; }
        public String getPrefix() { return prefix; }
    }

    /** Tolerant lexical context, including unfinished tags and quoted attributes. */
    public XmlContext xmlContext(String source, int cursor) {
        cursor = Math.max(0, Math.min(cursor, source.length()));
        Deque<String> stack = new ArrayDeque<>();
        int open = -1;
        char quote = 0;
        for (int i=0; i<cursor; i++) {
            char c = source.charAt(i);
            if (open < 0) {
                if (c == '<') {
                    if (source.startsWith("<!--",i) || source.startsWith("<![CDATA[",i) || source.startsWith("<?",i)) {
                        String endToken = source.startsWith("<!--",i) ? "-->" : source.startsWith("<?",i) ? "?>" : "]]>";
                        int end = source.indexOf(endToken,i+2);
                        if (end < 0 || end + endToken.length() > cursor) return null;
                        i = end + endToken.length()-1;
                    } else open = i;
                }
            } else if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '<') open = i;
            else if (c == '>') {
                String token = source.substring(open+1,i).trim();
                Matcher matcher = TAG.matcher(token);
                if (matcher.find()) {
                    String name = matcher.group(1);
                    if (token.startsWith("/")) {
                        if (!stack.isEmpty() && stack.contains(name)) {
                            while (!stack.pop().equals(name)) { }
                        }
                    } else if (!token.endsWith("/")) stack.push(name);
                }
                open = -1;
            }
        }
        String parent = stack.isEmpty() ? "" : stack.peek();
        if (open < 0) {
            int start = cursor;
            while (start > 0 && isValueChar(source.charAt(start-1))) start--;
            String prefix = source.substring(start,cursor);
            if (prefix.startsWith("@") || prefix.startsWith("?"))
                return new XmlContext(start,prefix,parent,"","",false,false,true,"");
            return null;
        }
        String body = source.substring(open+1,cursor);
        boolean closing = body.startsWith("/");
        if (body.matches("/?[\\w.$:-]*")) {
            int start = open+1+(closing ? 1 : 0);
            return new XmlContext(start,source.substring(start,cursor),"",parent,"",true,closing,false,body);
        }
        Matcher tag = TAG.matcher(body);
        if (!tag.find() || closing) return null;
        String name = tag.group(1);
        if (quote != 0) {
            Matcher attr = ATTR.matcher(body);
            if (!attr.find()) return null;
            String value = attr.group(3);
            int split = value.lastIndexOf('|');
            String prefix = value.substring(split+1).trim();
            return new XmlContext(cursor-prefix.length(),prefix,name,parent,attr.group(1),false,false,true,body);
        }
        int start = cursor;
        while (start > open+1 && isNameChar(source.charAt(start-1))) start--;
        if (start > open+1 && !Character.isWhitespace(source.charAt(start-1))) return null;
        return new XmlContext(start,source.substring(start,cursor),name,parent,"",false,false,false,body);
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c=='_' || c=='-' || c==':' || c=='.' || c=='$';
    }
    private static boolean isValueChar(char c) { return isNameChar(c) || c=='@' || c=='?' || c=='/' || c=='+'; }

    public List<CompletionCandidate> suggestXml(AndroidResourceIndex.Snapshot index, String path,
                                                  String source, int cursor, boolean force) {
        XmlContext ctx = xmlContext(source,cursor);
        if (ctx == null) return Collections.emptyList();
        Map<String, CompletionCandidate> list = new LinkedHashMap<>();
        String kind = fileKind(path);
        String tag = simple(ctx.tag), parent = simple(ctx.parent);
        Map<String,String> prefixes = namespaces(source);
        if (ctx.tagName) {
            Collection<String> tags = ctx.closing ? Collections.singleton(ctx.parent) : tags(kind,parent,index);
            for (String name : tags) add(list,name,name,"XML element",SuggestionKind.CLASS_TYPE,0,ctx.prefix);
        } else if (ctx.value) {
            String local = ctx.attribute.substring(ctx.attribute.lastIndexOf(':')+1);
            String uri = namespaceOf(ctx.attribute,prefixes);
            AndroidResourceIndex.Attribute a = ANDROID_URI.equals(uri) ? index.framework.attributes.get(local)
                    : index.project.attributes.get(local);
            if (a == null && ANDROID_URI.equals(uri)) a = fallbackAttribute(local);
            if (a != null) {
                for (String v : a.values) add(list,v,v,"Attribute value",SuggestionKind.FIELD,0,ctx.prefix);
                if (a.formats.contains("boolean")) for (String v : Arrays.asList("true","false"))
                    add(list,v,v,"boolean",SuggestionKind.FIELD,0,ctx.prefix);
            }
            if ("values".equals(kind) && "attr".equals(tag) && "format".equals(local)) {
                for (String value : Arrays.asList("reference","string","integer","boolean","color","float","dimension","fraction","enum","flags"))
                    add(list,value,value,"Attribute format",SuggestionKind.FIELD,0,ctx.prefix);
            }
            if ("values".equals(kind) && "item".equals(tag) && "type".equals(local)) {
                for (String value : Arrays.asList("id","string","dimen","color","bool","integer","drawable","style","array"))
                    add(list,value,value,"Resource type",SuggestionKind.FIELD,0,ctx.prefix);
            }
            references(list,index,ctx.prefix,a,local,force);
        } else {
            Set<String> used = new HashSet<>();
            Matcher usedMatcher = USED_ATTR.matcher(ctx.openTag);
            while (usedMatcher.find()) used.add(usedMatcher.group(1));
            Set<String> framework = frameworkAttrs(index.framework,kind,tag,parent);
            Set<String> custom = new TreeSet<>();
            Set<String> own = index.project.styleables.get(tag);
            if (own != null) custom.addAll(own);
            if (kind.equals("layout")) {
                Set<String> layout = index.project.styleables.get(parent+"_Layout");
                if (layout != null) custom.addAll(layout);
                if (own == null) custom.addAll(index.project.attributes.keySet());
            }
            String androidPrefix = prefixFor(prefixes,ANDROID_URI,"android");
            String appPrefix = prefixFor(prefixes,AUTO_URI,"app");
            if (!index.namespace.isEmpty()) {
                String uri = "http://schemas.android.com/apk/res/"+index.namespace;
                appPrefix = prefixFor(prefixes,uri,appPrefix);
            }
            for (String n : framework) if (!n.contains(":")) attribute(list,androidPrefix+":"+n,ctx,source,cursor,used);
            for (String n : custom) if (!n.contains(":")) attribute(list,appPrefix+":"+n,ctx,source,cursor,used);
            for (String n : plainAttrs(kind,tag)) attribute(list,n,ctx,source,cursor,used);
            if (ctx.parent.isEmpty()) {
                namespaceCandidate(list,"xmlns:android",ANDROID_URI,ctx,used);
                namespaceCandidate(list,"xmlns:app",AUTO_URI,ctx,used);
            }
        }
        return finish(list);
    }

    private static String fileKind(String path) {
        String p = path.replace('\\','/');
        if (p.endsWith("AndroidManifest.xml")) return "manifest";
        Matcher m = Pattern.compile("(?:^|/)res/([a-zA-Z]+)(?:-[^/]+)?/").matcher(p);
        return m.find() ? m.group(1) : "xml";
    }
    private static String simple(String v) { return v.substring(v.lastIndexOf('.')+1); }
    private static Map<String,String> namespaces(String source) {
        Map<String,String> map = new LinkedHashMap<>();
        Matcher m = XMLNS.matcher(source);
        while(m.find()) map.put(m.group(1),m.group(2));
        map.putIfAbsent("android",ANDROID_URI);
        map.putIfAbsent("app",AUTO_URI);
        return map;
    }
    private static String namespaceOf(String attr,Map<String,String> prefixes) {
        int colon = attr.indexOf(':');
        return colon < 0 ? "" : prefixes.getOrDefault(attr.substring(0,colon),"");
    }
    private static String prefixFor(Map<String,String> prefixes,String uri,String fallback) {
        for (Map.Entry<String,String> e : prefixes.entrySet()) if (uri.equals(e.getValue())) return e.getKey();
        return fallback;
    }

    private static Set<String> frameworkAttrs(AndroidResourceIndex.Symbols sdk,String kind,String tag,String parent) {
        Set<String> attrs = new TreeSet<>();
        if ("manifest".equals(kind)) {
            mergeStyle(attrs,sdk,"AndroidManifest"+camel(tag));
            if ("intent-filter".equals(tag)) mergeStyle(attrs,sdk,"AndroidManifestIntentFilter");
            if ("manifest".equals(tag)) mergeStyle(attrs,sdk,"AndroidManifest");
            if ("uses-sdk".equals(tag)) attrs.addAll(Arrays.asList("minSdkVersion","targetSdkVersion","maxSdkVersion"));
            if (Arrays.asList("activity","service","receiver","provider","uses-permission","permission").contains(tag)) attrs.add("name");
        } else if ("layout".equals(kind)) {
            mergeStyle(attrs,sdk,"View");
            mergeStyle(attrs,sdk,"ViewGroup_Layout");
            mergeStyle(attrs,sdk,"ViewGroup_MarginLayout");
            mergeStyle(attrs,sdk,tag);
            mergeStyle(attrs,sdk,parent+"_Layout");
            if (Arrays.asList("Button","EditText","CheckBox","RadioButton","Switch","ToggleButton","CheckedTextView","AutoCompleteTextView","MultiAutoCompleteTextView").contains(tag)) mergeStyle(attrs,sdk,"TextView");
            if (Arrays.asList("CheckBox","RadioButton","Switch","ToggleButton").contains(tag)) mergeStyle(attrs,sdk,"CompoundButton");
            attrs.addAll(Arrays.asList("id","layout_width","layout_height","visibility","background","padding"));
            if (Arrays.asList("TextView","Button","EditText","CheckBox","RadioButton","Switch").contains(tag))
                attrs.addAll(Arrays.asList("text","textColor","textSize","gravity"));
            if ("LinearLayout".equals(tag)) attrs.add("orientation");
            if ("LinearLayout".equals(parent)) attrs.add("layout_weight");
        } else {
            mergeStyle(attrs,sdk,camel(tag));
            if ("drawable".equals(kind)) {
                mergeStyle(attrs,sdk,camel(tag)+"Drawable");
                if ("shape".equals(parent)) mergeStyle(attrs,sdk,"GradientDrawable"+camel(tag));
                if ("shape".equals(tag)) mergeStyle(attrs,sdk,"GradientDrawable");
                if ("vector".equals(tag)) mergeStyle(attrs,sdk,"VectorDrawable");
            }
            if ("menu".equals(kind)) mergeStyle(attrs,sdk,"Menu"+camel(tag));
            if ("anim".equals(kind)) {
                mergeStyle(attrs,sdk,"Animation");
                mergeStyle(attrs,sdk,camel(tag)+"Animation");
                if ("set".equals(tag)) mergeStyle(attrs,sdk,"AnimationSet");
            }
            if ("animator".equals(kind)) {
                mergeStyle(attrs,sdk,"Animator");
                if ("objectAnimator".equals(tag)) mergeStyle(attrs,sdk,"PropertyAnimator");
                if ("set".equals(tag)) mergeStyle(attrs,sdk,"AnimatorSet");
            }
            if ("item".equals(tag) && "selector".equals(parent)) {
                mergeStyle(attrs,sdk,"StateListDrawableItem");
                mergeStyle(attrs,sdk,"ColorStateListItem");
            }
        }
        if (!sdk.publicNames.isEmpty()) attrs.retainAll(sdk.visibleNames("attr"));
        return attrs;
    }
    private static void mergeStyle(Set<String> attrs,AndroidResourceIndex.Symbols sdk,String key) {
        attrs.addAll(sdk.styleables.getOrDefault(key,Collections.emptySet()));
    }
    private static String camel(String tag) {
        StringBuilder b = new StringBuilder();
        for (String part : tag.split("[-_]")) if (!part.isEmpty()) b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        return b.toString();
    }
    private static Collection<String> tags(String kind,String parent,AndroidResourceIndex.Snapshot index) {
        switch (kind) {
            case "layout": return Arrays.asList("LinearLayout","RelativeLayout","FrameLayout","ScrollView","HorizontalScrollView","TextView","Button","EditText","ImageView","CheckBox","RadioButton","RadioGroup","Switch","ProgressBar","Space","View","ViewStub","include","merge","androidx.constraintlayout.widget.ConstraintLayout");
            case "values": return parent.isEmpty() ? Collections.singleton("resources")
                    : "declare-styleable".equals(parent) ? Collections.singleton("attr")
                    : "attr".equals(parent) ? Arrays.asList("enum","flag")
                    : Arrays.asList("string","string-array","integer-array","color","dimen","bool","integer","style","item","plurals","array","attr","declare-styleable","fraction");
            case "manifest":
                if (parent.isEmpty()) return Collections.singleton("manifest");
                if ("manifest".equals(parent)) return Arrays.asList("application","uses-sdk","uses-permission","uses-feature","permission","queries","instrumentation");
                if ("application".equals(parent)) return Arrays.asList("activity","activity-alias","service","receiver","provider","meta-data","uses-library");
                if ("intent-filter".equals(parent)) return Arrays.asList("action","category","data");
                return Arrays.asList("intent-filter","meta-data");
            case "menu": return parent.isEmpty() ? Collections.singleton("menu") : Arrays.asList("item","group","menu");
            case "drawable": return Arrays.asList("shape","selector","item","layer-list","vector","path","solid","stroke","corners","gradient","size","padding","inset","ripple","bitmap");
            case "color": return parent.isEmpty() ? Collections.singleton("selector") : Collections.singleton("item");
            case "anim": return Arrays.asList("set","alpha","scale","translate","rotate");
            case "animator": return Arrays.asList("set","animator","objectAnimator","propertyValuesHolder","keyframe");
            case "navigation": return Arrays.asList("navigation","fragment","activity","action","argument","deepLink","include");
            default: return Collections.emptyList();
        }
    }
    private static Collection<String> plainAttrs(String kind,String tag) {
        if ("values".equals(kind)) {
            if ("attr".equals(tag)) return Arrays.asList("name","format");
            if ("item".equals(tag)) return Arrays.asList("name","type","quantity");
            if ("enum".equals(tag) || "flag".equals(tag)) return Arrays.asList("name","value");
            if ("style".equals(tag)) return Arrays.asList("name","parent");
            return Collections.singleton("name");
        }
        if ("manifest".equals(kind) && "manifest".equals(tag)) return Collections.singleton("package");
        if ("layout".equals(kind) && "include".equals(tag)) return Collections.singleton("layout");
        return Collections.emptyList();
    }
    private static AndroidResourceIndex.Attribute fallbackAttribute(String name) {
        AndroidResourceIndex.Attribute a = new AndroidResourceIndex.Attribute();
        if ("layout_width".equals(name)||"layout_height".equals(name)) { a.values.addAll(Arrays.asList("match_parent","wrap_content")); a.formats.add("dimension"); }
        else if ("orientation".equals(name)) a.values.addAll(Arrays.asList("horizontal","vertical"));
        else if ("visibility".equals(name)) a.values.addAll(Arrays.asList("visible","invisible","gone"));
        return a;
    }
    private static void references(Map<String,CompletionCandidate> list,AndroidResourceIndex.Snapshot index,
                                   String prefix,AndroidResourceIndex.Attribute attr,String name,boolean force) {
        if (!prefix.startsWith("@") && !prefix.startsWith("?") && !(prefix.isEmpty() && force)) return;
        boolean theme = prefix.startsWith("?");
        boolean android = prefix.startsWith("@android:") || prefix.startsWith("?android:");
        AndroidResourceIndex.Symbols symbols = android ? index.framework : index.project;
        String base = theme ? (android ? "?android:" : "?") : (android ? "@android:" : "@");
        if (!theme && prefix.startsWith("@+")) return;
        Set<String> types = new TreeSet<>(android && !symbols.publicNames.isEmpty() ? symbols.publicNames.keySet() : symbols.names.keySet());
        if (theme) { types.clear(); types.add("attr"); }
        if ("id".equals(name)) { types.retainAll(Collections.singleton("id")); }
        else if (attr != null && !attr.formats.isEmpty() && !attr.formats.contains("reference") && !theme) {
            Set<String> allowed = new HashSet<>();
            for (String f : attr.formats) {
                if ("dimension".equals(f)) allowed.add("dimen");
                else if ("boolean".equals(f)) allowed.add("bool");
                else allowed.add(f);
            }
            types.retainAll(allowed);
        }
        for (String type : types) {
            if ("styleable".equals(type)) continue;
            String stem = base+type+"/";
            if (!prefix.contains("/")) add(list,stem,stem,"Resource type",SuggestionKind.CLASS_TYPE,0,prefix);
            else if (prefix.startsWith(stem)) for (String n : android ? symbols.visibleNames(type) : symbols.names(type))
                add(list,stem+n,stem+n,"Resource reference",SuggestionKind.FIELD,0,prefix);
        }
        if (!android && !prefix.contains("/")) {
            String framework = theme ? "?android:" : "@android:";
            add(list,framework,framework,"Framework resources",SuggestionKind.CLASS_TYPE,0,prefix);
        }
    }
    private static void attribute(Map<String,CompletionCandidate> list,String name,XmlContext ctx,String source,int cursor,Set<String> used) {
        if (used.contains(name)) return;
        int i = Math.min(cursor,source.length());
        while (i<source.length() && Character.isWhitespace(source.charAt(i))) i++;
        boolean hasEquals = i<source.length() && source.charAt(i)=='=';
        String prefix = ctx.prefix;
        if (!prefix.contains(":") && name.contains(":") &&
                name.substring(name.indexOf(':')+1).toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
            prefix = "";
        }
        add(list,name,hasEquals ? name : name+"=\"\"","XML attribute",SuggestionKind.FIELD,hasEquals ? 0 : 1,prefix);
    }
    private static void namespaceCandidate(Map<String,CompletionCandidate> list,String name,String uri,XmlContext ctx,Set<String> used) {
        if (!used.contains(name)) add(list,name,name+"=\""+uri+"\"","XML namespace",SuggestionKind.FIELD,0,ctx.prefix);
    }
    private static void add(Map<String,CompletionCandidate> list,String label,String insertion,String detail,SuggestionKind kind,int offset,String prefix) {
        if (label.isEmpty() || !label.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) return;
        list.putIfAbsent(label,new CompletionCandidate(label,insertion,detail,"",kind,offset,100+(label.equals(prefix)?10:0)));
    }
    private static List<CompletionCandidate> finish(Map<String,CompletionCandidate> list) {
        List<CompletionCandidate> out = new ArrayList<>(list.values());
        Collections.sort(out);
        return out.size() > MAX ? new ArrayList<>(out.subList(0,MAX)) : out;
    }
}
