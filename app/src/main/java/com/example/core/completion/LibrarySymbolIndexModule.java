package com.example.core.completion;

import com.example.core.analyzer.AnalysisSnapshot;
import com.example.core.analyzer.CodeSymbol;
import com.example.core.analyzer.JavaCodeAnalyzer;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic Classpath, Bytecode Archive (.jar/.aar), and Multi-File Project AST Symbol Indexer.
 * Responsibility:
 * 1. Parse and cache classes, methods, fields, and superclass links from project app/libs/*.jar|*.aar
 *    and Gradle caches (gradle-home/caches/...) using {@link BytecodeClassFileExtractor} keyed by
 *    file modification timestamp (zero repeated disk I/O).
 * 2. Parse and cache classes, methods, and fields from all project .java files and live editor buffers
 *    using {@link JavaCodeAnalyzer}.
 * 3. Introspect runtime classpath classes and library superclasses via {@link RuntimeClassIntrospector}.
 */
public final class LibrarySymbolIndexModule {

    private static final class CachedArchiveEntry {
        final long lastModified;
        final long fileLength;
        final List<CompletionCandidate> classCandidates;
        final Map<String, List<CompletionCandidate>> membersByTypeKey;
        final Map<String, String> typeToFqcn;
        final Map<String, String> superClassByTypeKey;

        CachedArchiveEntry(
                long lastModified,
                long fileLength,
                List<CompletionCandidate> classCandidates,
                Map<String, List<CompletionCandidate>> membersByTypeKey,
                Map<String, String> typeToFqcn,
                Map<String, String> superClassByTypeKey
        ) {
            this.lastModified = lastModified;
            this.fileLength = fileLength;
            this.classCandidates = classCandidates;
            this.membersByTypeKey = membersByTypeKey;
            this.typeToFqcn = typeToFqcn;
            this.superClassByTypeKey = superClassByTypeKey;
        }
    }

    private static final class CachedParsedClass {
        final String fqcn;
        final String simpleName;
        final String superClassName;
        final CompletionCandidate classCandidate;
        final List<CompletionCandidate> memberCandidates;

        CachedParsedClass(
                String fqcn,
                String simpleName,
                String superClassName,
                CompletionCandidate classCandidate,
                List<CompletionCandidate> memberCandidates
        ) {
            this.fqcn = fqcn;
            this.simpleName = simpleName;
            this.superClassName = superClassName;
            this.classCandidate = classCandidate;
            this.memberCandidates = memberCandidates;
        }
    }

    private static final class CachedJavaSourceEntry {
        final long lastModified;
        final long fileLength;
        final int contentHash;
        final List<CachedParsedClass> parsedClasses;

        CachedJavaSourceEntry(
                long lastModified,
                long fileLength,
                int contentHash,
                List<CachedParsedClass> parsedClasses
        ) {
            this.lastModified = lastModified;
            this.fileLength = fileLength;
            this.contentHash = contentHash;
            this.parsedClasses = parsedClasses;
        }
    }

    private static final ConcurrentHashMap<String, CachedArchiveEntry> ARCHIVE_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CachedJavaSourceEntry> JAVA_SOURCE_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CachedJavaSourceEntry> IN_MEMORY_SOURCE_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<File>> GRADLE_CACHE_LOOKUP = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<File>> INDEXED_ARCHIVES_BY_MODULE = new ConcurrentHashMap<>();

    private final BytecodeClassFileExtractor bytecodeExtractor = new BytecodeClassFileExtractor();
    private final JavaCodeAnalyzer javaCodeAnalyzer = new JavaCodeAnalyzer();
    private final RuntimeClassIntrospector runtimeIntrospector = RuntimeClassIntrospector.getInstance();

    private final Map<String, List<CompletionCandidate>> libraryClassesByModuleKey = new ConcurrentHashMap<>();
    private final Map<String, List<CompletionCandidate>> receiverMethodsByTypeName = new ConcurrentHashMap<>();
    private volatile File appFilesDir;

    public LibrarySymbolIndexModule() {
    }

    public void setAppFilesDir(File appFilesDir) {
        if (appFilesDir != null && appFilesDir.isDirectory()) {
            this.appFilesDir = appFilesDir;
        }
    }

    /**
     * Evicts cached lookup entries for a specific dependency module when it is removed from app/build.gradle.
     */
    public void evictDependencyModule(File projectRootDir, String moduleKey) {
        if (moduleKey == null || moduleKey.isEmpty()) {
            return;
        }
        if (projectRootDir != null) {
            GRADLE_CACHE_LOOKUP.remove(projectRootDir.getAbsolutePath() + "|" + moduleKey);
        }
        GRADLE_CACHE_LOOKUP.remove("|" + moduleKey);
    }

    /**
     * Indexes an in-memory Java source buffer (such as the currently active editor buffer
     * or any unsaved open tab) so classes, inner classes, methods, and fields are immediately
     * available for completion without requiring a disk save.
     */
    public void updateInMemorySource(String bufferKey, String sourceContent) {
        if (bufferKey == null || sourceContent == null) {
            return;
        }
        int hash = sourceContent.hashCode();
        int len = sourceContent.length();
        CachedJavaSourceEntry existing = IN_MEMORY_SOURCE_CACHE.get(bufferKey);
        if (existing != null && existing.contentHash == hash && existing.fileLength == len) {
            return;
        }
        List<CachedParsedClass> classes = buildParsedClassesFromContent(sourceContent, "");
        IN_MEMORY_SOURCE_CACHE.put(
                bufferKey,
                new CachedJavaSourceEntry(System.currentTimeMillis(), len, hash, classes)
        );
    }

    /**
     * Collects all class, constructor, and member completion candidates from:
     * 1. Live in-memory editor buffers (active file + open tabs)
     * 2. Active Gradle dependencies (dynamically scanning downloaded Gradle cache JARs/AARs + background-cached Maven artifacts)
     * 3. JAR/AAR files in app/libs/ and libs/ (parsed via JVM bytecode extractor and cached in memory)
     * 4. Project Java source files in app/src/main/java (parsed via JavaCodeAnalyzer and cached in memory)
     */
    public List<CompletionCandidate> scanAvailableLibrarySymbols(
            File projectRootDir,
            Set<String> enabledDependencyKeys
    ) {
        List<CompletionCandidate> result = new ArrayList<>();

        File resolvedFilesDir = resolveAppFilesDir(projectRootDir);
        if (resolvedFilesDir != null) {
            runtimeIntrospector.indexPlatformAndroidJarIfPresent(resolvedFilesDir);
        }

        // 0. Live in-memory classes (current file & open tabs)
        for (CachedJavaSourceEntry memEntry : IN_MEMORY_SOURCE_CACHE.values()) {
            for (CachedParsedClass cls : memEntry.parsedClasses) {
                if (cls.classCandidate != null) {
                    result.add(cls.classCandidate);
                }
            }
        }

        // 1. Symbols from enabled Gradle dependencies
        if (enabledDependencyKeys != null && !enabledDependencyKeys.isEmpty()) {
            Set<File> seenArchives = new LinkedHashSet<>();
            for (String moduleKey : enabledDependencyKeys) {
                List<File> cachedArchives = findGradleCachedArchivesForModule(projectRootDir, moduleKey);
                int addedForModule = 0;
                for (File archive : cachedArchives) {
                    if (seenArchives.add(archive)) {
                        CachedArchiveEntry entry = getOrParseArchive(archive);
                        if (entry != null && !entry.classCandidates.isEmpty()) {
                            result.addAll(entry.classCandidates);
                            addedForModule += entry.classCandidates.size();
                        }
                    } else {
                        CachedArchiveEntry entry = getOrParseArchive(archive);
                        if (entry != null) {
                            addedForModule += entry.classCandidates.size();
                        }
                    }
                }
                if (addedForModule == 0) {
                    List<CompletionCandidate> depSymbols = libraryClassesByModuleKey.get(moduleKey);
                    if (depSymbols != null) {
                        result.addAll(depSymbols);
                    }
                }
            }
        }

        // 2. Scan app/libs/*.jar|*.aar, libs/*.jar|*.aar, and project .java files
        if (projectRootDir != null && projectRootDir.exists()) {
            scanArchivesInDirectory(new File(projectRootDir, "app/libs"), result);
            scanArchivesInDirectory(new File(projectRootDir, "libs"), result);

            File javaSrcDir = new File(projectRootDir, "app/src/main/java");
            scanProjectJavaFiles(javaSrcDir, result);
        }

        return result;
    }

    /**
     * Downloads a Maven dependency (.jar or .aar) and its direct sub-artifacts in the background
     * (even before a Gradle build is run) and indexes all public classes, methods, and fields
     * from its bytecode into the in-memory completion cache.
     *
     * @return total number of bytecode classes indexed for this dependency
     */
    public int prefetchAndIndexDependency(File appFilesDir, File projectRootDir, String coordinate) {
        if (appFilesDir == null || coordinate == null || coordinate.trim().isEmpty()) {
            return 0;
        }
        setAppFilesDir(appFilesDir);

        String[] parts = coordinate.trim().split(":");
        String moduleKey = parts.length >= 2 ? (parts[0].trim() + ":" + parts[1].trim()) : "";
        if (!moduleKey.isEmpty()) {
            evictDependencyModule(projectRootDir, moduleKey);
        }

        List<File> downloaded = MavenArtifactCacheDownloader.getInstance()
                .ensureArtifactCached(appFilesDir, coordinate);

        Set<File> combinedArchives = new LinkedHashSet<>();
        if (downloaded != null) {
            combinedArchives.addAll(downloaded);
        }
        if (!moduleKey.isEmpty()) {
            List<File> discovered = findGradleCachedArchivesForModule(projectRootDir, moduleKey);
            if (discovered != null) {
                combinedArchives.addAll(discovered);
            }
        }

        List<File> finalArchiveList = Collections.unmodifiableList(new ArrayList<>(combinedArchives));
        List<CompletionCandidate> moduleClassCandidates = new ArrayList<>();
        int totalIndexedClasses = 0;

        for (File archive : finalArchiveList) {
            CachedArchiveEntry parsed = getOrParseArchive(archive);
            if (parsed != null) {
                totalIndexedClasses += parsed.classCandidates.size();
                moduleClassCandidates.addAll(parsed.classCandidates);
            }
        }

        if (!moduleKey.isEmpty() && !finalArchiveList.isEmpty()) {
            INDEXED_ARCHIVES_BY_MODULE.put(moduleKey, finalArchiveList);
            String cacheKey = (projectRootDir != null ? projectRootDir.getAbsolutePath() : "") + "|" + moduleKey;
            GRADLE_CACHE_LOOKUP.put(cacheKey, finalArchiveList);
            if (!moduleClassCandidates.isEmpty()) {
                libraryClassesByModuleKey.put(
                        moduleKey,
                        Collections.unmodifiableList(moduleClassCandidates)
                );
            }
        }
        return totalIndexedClasses;
    }

    /**
     * Clears cached lookup paths so newly downloaded Gradle build artifacts are discovered immediately.
     */
    public void invalidateGradleCacheLookup() {
        GRADLE_CACHE_LOOKUP.clear();
    }

    /**
     * Dynamically retrieves all methods and fields for a given receiver type or variable name,
     * combining:
     * 1. Live in-memory editor classes & project .java classes (including inner/secondary classes and superclass chain)
     * 2. Bytecode-extracted .jar/.aar classes (methods, fields & superclass chain parsed from 0xCAFEBABE constant pool)
     * 3. Live JVM / Android SDK runtime reflection via {@link RuntimeClassIntrospector}
     * 4. Comprehensive library class member metadata & Android SDK superclass inheritance
     */
    public List<CompletionCandidate> getReceiverMembersForType(String receiverNameOrType) {
        return getReceiverMembersForType(receiverNameOrType, null, null, "", false);
    }

    public List<CompletionCandidate> getReceiverMembersForType(
            String receiverNameOrType,
            File projectRootDir,
            Set<String> enabledDependencyKeys,
            Map<String, String> fileImports
    ) {
        if (projectRootDir != null || (enabledDependencyKeys != null && !enabledDependencyKeys.isEmpty())) {
            scanAvailableLibrarySymbols(projectRootDir, enabledDependencyKeys);
        }
        return getReceiverMembersForTypeInternal(
                receiverNameOrType,
                projectRootDir,
                enabledDependencyKeys,
                fileImports,
                "",
                false,
                0
        );
    }

    public List<CompletionCandidate> getReceiverMembersForType(
            String receiverNameOrType,
            File projectRootDir,
            Map<String, String> fileImports,
            String currentPackage,
            boolean staticOnly
    ) {
        return getReceiverMembersForTypeInternal(
                receiverNameOrType,
                projectRootDir,
                null,
                fileImports,
                currentPackage,
                staticOnly,
                0
        );
    }

    private List<CompletionCandidate> getReceiverMembersForTypeInternal(
            String receiverNameOrType,
            File projectRootDir,
            Set<String> enabledDependencyKeys,
            Map<String, String> fileImports,
            String currentPackage,
            boolean staticOnly,
            int recursionDepth
    ) {
        if (receiverNameOrType == null || receiverNameOrType.isEmpty() || recursionDepth > 5) {
            return Collections.emptyList();
        }
        String cleaned = RuntimeClassIntrospector.stripGenericsAndArray(receiverNameOrType);
        if (fileImports != null && fileImports.containsKey(cleaned)) {
            cleaned = fileImports.get(cleaned);
        }
        String simple = cleaned.contains(".")
                ? cleaned.substring(cleaned.lastIndexOf('.') + 1)
                : cleaned;

        // Also compute Outer.Inner if cleaned is pkg.Outer.Inner
        String outerAndInner = simple;
        if (cleaned.contains(".")) {
            String[] segments = cleaned.split("\\.");
            if (segments.length >= 2) {
                String secondLast = segments[segments.length - 2];
                if (!secondLast.isEmpty() && Character.isUpperCase(secondLast.charAt(0))) {
                    outerAndInner = secondLast + "." + simple;
                }
            }
        }

        List<CompletionCandidate> combined = new ArrayList<>();
        Set<String> discoveredSuperTypes = new LinkedHashSet<>();

        // 1. Check live in-memory buffers first (so unsaved edits & same-file classes are always up to date)
        boolean foundInMemory = false;
        for (CachedJavaSourceEntry memEntry : IN_MEMORY_SOURCE_CACHE.values()) {
            for (CachedParsedClass cls : memEntry.parsedClasses) {
                if (cls.simpleName.equals(simple) || cls.fqcn.equals(cleaned)) {
                    combined.addAll(cls.memberCandidates);
                    foundInMemory = true;
                    if (cls.superClassName != null && !cls.superClassName.isEmpty()) {
                        discoveredSuperTypes.add(cls.superClassName);
                    }
                }
            }
        }

        // 2. Check cached Project .java classes on disk
        for (CachedJavaSourceEntry srcEntry : JAVA_SOURCE_CACHE.values()) {
            for (CachedParsedClass cls : srcEntry.parsedClasses) {
                if (cls.simpleName.equals(simple) || cls.fqcn.equals(cleaned)) {
                    combined.addAll(cls.memberCandidates);
                    if (!foundInMemory && cls.superClassName != null && !cls.superClassName.isEmpty()) {
                        discoveredSuperTypes.add(cls.superClassName);
                    }
                }
            }
        }

        // 3. Check cached Bytecode .jar / .aar archives (by FQCN, Outer.Inner, and simpleName)
        List<CachedArchiveEntry> activeArchives = resolveActiveArchiveEntries(projectRootDir, enabledDependencyKeys);
        for (CachedArchiveEntry archiveEntry : activeArchives) {
            List<CompletionCandidate> byFqcn = archiveEntry.membersByTypeKey.get(cleaned);
            if (byFqcn != null) {
                combined.addAll(byFqcn);
            }
            if (!outerAndInner.equals(cleaned)) {
                List<CompletionCandidate> byNested = archiveEntry.membersByTypeKey.get(outerAndInner);
                if (byNested != null) {
                    combined.addAll(byNested);
                }
            }
            if (!simple.equals(cleaned) && !simple.equals(outerAndInner)) {
                List<CompletionCandidate> bySimple = archiveEntry.membersByTypeKey.get(simple);
                if (bySimple != null) {
                    combined.addAll(bySimple);
                }
            }
            String superFromFqcn = archiveEntry.superClassByTypeKey.get(cleaned);
            if (superFromFqcn != null && !superFromFqcn.isEmpty() && !"java.lang.Object".equals(superFromFqcn)) {
                discoveredSuperTypes.add(superFromFqcn);
            } else {
                String superFromSimple = archiveEntry.superClassByTypeKey.get(simple);
                if (superFromSimple != null && !superFromSimple.isEmpty() && !"java.lang.Object".equals(superFromSimple)) {
                    discoveredSuperTypes.add(superFromSimple);
                }
            }
        }

        // 4. Check library receiver member catalog (supports all Gradle dependency classes even before build/download)
        List<CompletionCandidate> byOuterInner = receiverMethodsByTypeName.get(outerAndInner);
        if (byOuterInner != null) {
            combined.addAll(byOuterInner);
        }
        if (!simple.equals(outerAndInner)) {
            List<CompletionCandidate> bySimple = receiverMethodsByTypeName.get(simple);
            if (bySimple != null) {
                combined.addAll(bySimple);
            }
        }

        // 5. Dynamically introspect via JVM / Android Runtime Reflection
        String resolvedFqcn = runtimeIntrospector.resolveClassFqcn(cleaned, fileImports, currentPackage);
        if (!resolvedFqcn.isEmpty()) {
            RuntimeClassIntrospector.ClassMemberIndex reflected = runtimeIntrospector.introspectClass(resolvedFqcn);
            if (reflected != null) {
                combined.addAll(staticOnly ? reflected.staticMembers : reflected.instanceMembers);
            }
        }

        // 6. Recursively include inherited members from any discovered superclass (project, bytecode, or Android SDK base widget/activity)
        for (String superType : discoveredSuperTypes) {
            if (!superType.equals(simple) && !superType.equals(cleaned) && !superType.equals(outerAndInner)) {
                combined.addAll(getReceiverMembersForTypeInternal(
                        superType,
                        projectRootDir,
                        enabledDependencyKeys,
                        fileImports,
                        currentPackage,
                        staticOnly,
                        recursionDepth + 1
                ));
            }
        }

        // 7. Include standard java.lang.Object methods at top level if not already included via reflection
        if (!combined.isEmpty() && resolvedFqcn.isEmpty() && recursionDepth == 0) {
            RuntimeClassIntrospector.ClassMemberIndex objIdx = runtimeIntrospector.introspectClass("java.lang.Object");
            if (objIdx != null) {
                combined.addAll(objIdx.instanceMembers);
            }
        }

        return combined;
    }

    /** Read only the requested SDK class and its superclass, not the entire android.jar. */
    public List<CompletionCandidate> getSdkMethodSignatures(String fqcn, File projectRootDir) {
        File filesDir = resolveAppFilesDir(projectRootDir);
        if (filesDir == null || fqcn == null || !fqcn.startsWith("android.")) return Collections.emptyList();
        File jar = new File(filesDir, "tools/android-sdk/platforms/android-36/android.jar");
        if (!jar.isFile()) {
            File[] platforms = new File(filesDir, "tools/android-sdk/platforms").listFiles(File::isDirectory);
            int latest = -1;
            if (platforms != null) for (File platform : platforms) {
                try {
                    int api = Integer.parseInt(platform.getName().replaceFirst("^android-", ""));
                    File candidate = new File(platform, "android.jar");
                    if (api > latest && candidate.isFile()) { latest = api; jar = candidate; }
                } catch (NumberFormatException ignored) {}
            }
        }
        if (!jar.isFile()) return Collections.emptyList();
        String key = jar.getAbsolutePath() + "|" + jar.lastModified() + "|" + jar.length() + "|" + fqcn;
        List<CompletionCandidate> cached = sdkMethodCache.get(key);
        if (cached != null) return cached;
        List<CompletionCandidate> result = new ArrayList<>();
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar)) {
            String current = fqcn;
            Set<String> visited = new LinkedHashSet<>();
            while (current != null && !current.isEmpty() && visited.add(current) && visited.size() <= 20) {
                String path = current.replace('.', '/') + ".class";
                java.util.zip.ZipEntry entry = zip.getEntry(path);
                while (entry == null && path.lastIndexOf('/') >= 0) {
                    int separator = path.lastIndexOf('/');
                    path = path.substring(0,separator) + "$" + path.substring(separator+1);
                    entry = zip.getEntry(path);
                }
                if (entry == null) break;
                BytecodeClassFileExtractor.ExtractedClassInfo cls;
                try (java.io.InputStream in = zip.getInputStream(entry)) {
                    cls = bytecodeExtractor.parseClassStream(in);
                }
                if (cls == null) break;
                for (BytecodeClassFileExtractor.ExtractedMember m : cls.members) {
                    if (!m.isMethod) continue;
                    StringBuilder sig = new StringBuilder(cls.simpleName).append('.').append(m.name).append('(');
                    for (int i=0; i<m.parameterTypes.size(); i++) {
                        if (i>0) sig.append(", ");
                        String type = m.parameterTypes.get(i);
                        if (m.isVarArgs && i==m.parameterTypes.size()-1 && type.endsWith("[]")) {
                            type = type.substring(0,type.length()-2)+"...";
                        }
                        sig.append(type);
                        if (i<m.parameterNames.size() && !m.parameterNames.get(i).isEmpty()) sig.append(' ').append(m.parameterNames.get(i));
                    }
                    sig.append(')');
                    result.add(new CompletionCandidate(m.name,m.name+"()",sig.toString(),m.returnOrFieldType,
                            SuggestionKind.METHOD,m.parameterTypes.isEmpty()?0:1,200));
                }
                current = cls.superClassFqcn;
            }
        } catch (Exception ignored) {}
        List<CompletionCandidate> immutable = Collections.unmodifiableList(result);
        if (sdkMethodCache.size() >= 128) sdkMethodCache.clear();
        sdkMethodCache.put(key,immutable);
        return immutable;
    }

    private final Map<String,List<CompletionCandidate>> sdkMethodCache = new ConcurrentHashMap<>();

    private List<CachedArchiveEntry> resolveActiveArchiveEntries(
            File projectRootDir,
            Set<String> enabledDependencyKeys
    ) {
        if (enabledDependencyKeys == null) {
            return new ArrayList<>(ARCHIVE_CACHE.values());
        }
        List<CachedArchiveEntry> result = new ArrayList<>();
        Set<File> seenFiles = new LinkedHashSet<>();

        for (String moduleKey : enabledDependencyKeys) {
            List<File> archives = findGradleCachedArchivesForModule(projectRootDir, moduleKey);
            for (File archive : archives) {
                if (seenFiles.add(archive)) {
                    CachedArchiveEntry entry = getOrParseArchive(archive);
                    if (entry != null) {
                        result.add(entry);
                    }
                }
            }
        }

        if (projectRootDir != null && projectRootDir.exists()) {
            File[] libDirs = {
                    new File(projectRootDir, "app/libs"),
                    new File(projectRootDir, "libs")
            };
            for (File libDir : libDirs) {
                if (libDir.isDirectory()) {
                    File[] files = libDir.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            if (f.isFile()) {
                                String lower = f.getName().toLowerCase();
                                if ((lower.endsWith(".jar") || lower.endsWith(".aar")) && seenFiles.add(f)) {
                                    CachedArchiveEntry entry = getOrParseArchive(f);
                                    if (entry != null) {
                                        result.add(entry);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return result;
    }

    /**
     * Resolves a short class name to its fully-qualified class name across in-memory sources,
     * project sources, bytecode archives, enabled dependencies, and the runtime classpath.
     */
    public String resolveClassFqcn(
            String simpleOrFqcn,
            File projectRootDir,
            Set<String> enabledDependencyKeys,
            Map<String, String> fileImports,
            String currentPackage
    ) {
        if (simpleOrFqcn == null || simpleOrFqcn.isEmpty()) {
            return "";
        }
        String cleaned = RuntimeClassIntrospector.stripGenericsAndArray(simpleOrFqcn);
        if (cleaned.contains(".")) {
            return cleaned;
        }
        if (fileImports != null && fileImports.containsKey(cleaned)) {
            return fileImports.get(cleaned);
        }
        for (CachedJavaSourceEntry memEntry : IN_MEMORY_SOURCE_CACHE.values()) {
            for (CachedParsedClass cls : memEntry.parsedClasses) {
                if (cls.simpleName.equals(cleaned)) {
                    return cls.fqcn;
                }
            }
        }
        for (CachedJavaSourceEntry srcEntry : JAVA_SOURCE_CACHE.values()) {
            for (CachedParsedClass cls : srcEntry.parsedClasses) {
                if (cls.simpleName.equals(cleaned)) {
                    return cls.fqcn;
                }
            }
        }
        List<CachedArchiveEntry> activeArchives = resolveActiveArchiveEntries(projectRootDir, enabledDependencyKeys);
        for (CachedArchiveEntry archiveEntry : activeArchives) {
            String fqcn = archiveEntry.typeToFqcn.get(cleaned);
            if (fqcn != null) {
                return fqcn;
            }
        }
        if (enabledDependencyKeys != null) {
            for (String key : enabledDependencyKeys) {
                List<CompletionCandidate> items = libraryClassesByModuleKey.get(key);
                if (items != null) {
                    for (CompletionCandidate item : items) {
                        if (cleaned.equals(item.getLabel()) && item.hasRequiredImport()) {
                            return item.getRequiredImportFqcn();
                        }
                    }
                }
            }
        } else {
            for (List<CompletionCandidate> items : libraryClassesByModuleKey.values()) {
                for (CompletionCandidate item : items) {
                    if (cleaned.equals(item.getLabel()) && item.hasRequiredImport()) {
                        return item.getRequiredImportFqcn();
                    }
                }
            }
        }
        return runtimeIntrospector.resolveClassFqcn(cleaned, fileImports, currentPackage);
    }

    private void scanArchivesInDirectory(File libsDir, List<CompletionCandidate> out) {
        if (libsDir == null || !libsDir.exists() || !libsDir.isDirectory()) {
            return;
        }
        File[] files = libsDir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (!file.isFile()) continue;
            String lower = file.getName().toLowerCase();
            if (!lower.endsWith(".jar") && !lower.endsWith(".aar")) {
                continue;
            }
            CachedArchiveEntry cached = getOrParseArchive(file);
            if (cached != null) {
                out.addAll(cached.classCandidates);
            }
        }
    }

    private CachedArchiveEntry getOrParseArchive(File archiveFile) {
        if (archiveFile == null || !archiveFile.isFile()) {
            return null;
        }
        String path = archiveFile.getAbsolutePath();
        long lastMod = archiveFile.lastModified();
        long len = archiveFile.length();

        CachedArchiveEntry existing = ARCHIVE_CACHE.get(path);
        if (existing != null && existing.lastModified == lastMod && existing.fileLength == len) {
            return existing;
        }

        List<BytecodeClassFileExtractor.ExtractedClassInfo> extractedClasses =
                bytecodeExtractor.extractFromArchive(archiveFile, 4000);
        List<CompletionCandidate> classCandidates = new ArrayList<>(extractedClasses.size());
        Map<String, List<CompletionCandidate>> membersByTypeKey = new LinkedHashMap<>();
        Map<String, String> typeToFqcn = new LinkedHashMap<>();
        Map<String, String> superClassByTypeKey = new LinkedHashMap<>();

        for (BytecodeClassFileExtractor.ExtractedClassInfo cls : extractedClasses) {
            typeToFqcn.putIfAbsent(cls.simpleName, cls.fqcn);
            if (cls.nestedSimpleName != null && !cls.nestedSimpleName.isEmpty()) {
                typeToFqcn.putIfAbsent(cls.nestedSimpleName, cls.fqcn);
            }
            if (cls.superClassFqcn != null && !cls.superClassFqcn.isEmpty()) {
                superClassByTypeKey.putIfAbsent(cls.fqcn, cls.superClassFqcn);
                superClassByTypeKey.putIfAbsent(cls.simpleName, cls.superClassFqcn);
                if (cls.nestedSimpleName != null && !cls.nestedSimpleName.isEmpty()) {
                    superClassByTypeKey.putIfAbsent(cls.nestedSimpleName, cls.superClassFqcn);
                }
            }

            // Add all public top-level classes AND public nested classes (e.g. Request.Builder, RecyclerView.Adapter, AlertDialog.Builder)
            boolean isTopLevel = cls.nestedSimpleName == null || !cls.nestedSimpleName.contains(".");
            if (isTopLevel) {
                classCandidates.add(new CompletionCandidate(
                        cls.simpleName,
                        cls.simpleName,
                        cls.fqcn + " (" + archiveFile.getName() + ")",
                        cls.kindLabel,
                        SuggestionKind.CLASS_TYPE,
                        0,
                        116,
                        cls.fqcn
                ));
            } else if (cls.nestedSimpleName != null && !cls.nestedSimpleName.isEmpty()) {
                int dotCount = 0;
                for (int i = 0; i < cls.nestedSimpleName.length(); i++) {
                    if (cls.nestedSimpleName.charAt(i) == '.') dotCount++;
                }
                if (dotCount == 1) {
                    int dotIdx = cls.nestedSimpleName.indexOf('.');
                    String outerSimple = cls.nestedSimpleName.substring(0, dotIdx);
                    String outerFqcn = cls.fqcn.substring(0, cls.fqcn.length() - (cls.nestedSimpleName.length() - dotIdx));
                    classCandidates.add(new CompletionCandidate(
                            cls.nestedSimpleName,
                            cls.nestedSimpleName,
                            cls.fqcn + " (" + archiveFile.getName() + ")",
                            cls.kindLabel,
                            SuggestionKind.CLASS_TYPE,
                            0,
                            112,
                            outerFqcn
                    ));
                    CompletionCandidate nestedMemberCandidate = new CompletionCandidate(
                            cls.simpleName,
                            cls.simpleName,
                            cls.nestedSimpleName + " (" + cls.kindLabel + ")",
                            cls.kindLabel,
                            SuggestionKind.CLASS_TYPE,
                            0,
                            194,
                            outerFqcn
                    );
                    membersByTypeKey.computeIfAbsent(outerFqcn, k -> new ArrayList<>()).add(nestedMemberCandidate);
                    membersByTypeKey.computeIfAbsent(outerSimple, k -> new ArrayList<>()).add(nestedMemberCandidate);
                }
            }

            if (!cls.members.isEmpty()) {
                List<CompletionCandidate> classMembers = new ArrayList<>(cls.members.size());
                String displayOwner = (cls.nestedSimpleName != null && !cls.nestedSimpleName.isEmpty())
                        ? cls.nestedSimpleName
                        : cls.simpleName;
                for (BytecodeClassFileExtractor.ExtractedMember m : cls.members) {
                    if (m.isMethod) {
                        StringBuilder sig = new StringBuilder();
                        sig.append(displayOwner).append('.').append(m.name).append('(');
                        for (int i = 0; i < m.parameterTypes.size(); i++) {
                            if (i > 0) sig.append(", ");
                            String type = m.parameterTypes.get(i);
                            if (m.isVarArgs && i == m.parameterTypes.size()-1 && type.endsWith("[]")) {
                                type = type.substring(0,type.length()-2) + "...";
                            }
                            sig.append(type);
                            if (i < m.parameterNames.size() && !m.parameterNames.get(i).isEmpty()) {
                                sig.append(' ').append(m.parameterNames.get(i));
                            }
                        }
                        sig.append(')');
                        int backOffset = m.parameterTypes.isEmpty() ? 0 : 1;
                        classMembers.add(new CompletionCandidate(
                                m.name,
                                m.name + "()",
                                sig.toString(),
                                m.returnOrFieldType,
                                SuggestionKind.METHOD,
                                backOffset,
                                198,
                                ""
                        ));
                    } else {
                        classMembers.add(new CompletionCandidate(
                                m.name,
                                m.name,
                                displayOwner + "." + m.name + " : " + m.returnOrFieldType,
                                m.returnOrFieldType,
                                SuggestionKind.FIELD,
                                0,
                                190,
                                ""
                        ));
                    }
                }

                membersByTypeKey.computeIfAbsent(cls.fqcn, k -> new ArrayList<>()).addAll(classMembers);
                if (cls.nestedSimpleName != null && !cls.nestedSimpleName.isEmpty()) {
                    membersByTypeKey.computeIfAbsent(cls.nestedSimpleName, k -> new ArrayList<>()).addAll(classMembers);
                }
                if (isTopLevel || !membersByTypeKey.containsKey(cls.simpleName)) {
                    membersByTypeKey.computeIfAbsent(cls.simpleName, k -> new ArrayList<>()).addAll(classMembers);
                }
            }
        }

        CachedArchiveEntry built = new CachedArchiveEntry(
                lastMod,
                len,
                Collections.unmodifiableList(classCandidates),
                membersByTypeKey,
                typeToFqcn,
                superClassByTypeKey
        );
        ARCHIVE_CACHE.put(path, built);
        return built;
    }

    private void scanProjectJavaFiles(File dir, List<CompletionCandidate> out) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children == null) return;

        for (File child : children) {
            if (child.isDirectory()) {
                scanProjectJavaFiles(child, out);
            } else if (child.getName().endsWith(".java")) {
                CachedJavaSourceEntry entry = getOrParseJavaSource(child);
                if (entry != null) {
                    for (CachedParsedClass cls : entry.parsedClasses) {
                        if (cls.classCandidate != null) {
                            out.add(cls.classCandidate);
                        }
                    }
                }
            }
        }
    }

    private CachedJavaSourceEntry getOrParseJavaSource(File javaFile) {
        String path = javaFile.getAbsolutePath();
        long lastMod = javaFile.lastModified();
        long len = javaFile.length();

        CachedJavaSourceEntry existing = JAVA_SOURCE_CACHE.get(path);
        if (existing != null && existing.lastModified == lastMod && existing.fileLength == len) {
            return existing;
        }

        String content = readTextFile(javaFile, 65536);
        String fallbackName = javaFile.getName();
        if (fallbackName.endsWith(".java")) {
            fallbackName = fallbackName.substring(0, fallbackName.length() - 5);
        }
        List<CachedParsedClass> parsedClasses = buildParsedClassesFromContent(content, fallbackName);
        CachedJavaSourceEntry built = new CachedJavaSourceEntry(
                lastMod,
                len,
                content.hashCode(),
                parsedClasses
        );
        JAVA_SOURCE_CACHE.put(path, built);
        return built;
    }

    private List<CachedParsedClass> buildParsedClassesFromContent(String content, String fallbackClassName) {
        List<JavaCodeAnalyzer.ParsedClassInfo> extracted = javaCodeAnalyzer.extractClasses(content);
        if (extracted.isEmpty() && fallbackClassName != null && !fallbackClassName.isEmpty()) {
            AnalysisSnapshot snapshot = javaCodeAnalyzer.analyze(content);
            String pkg = snapshot.getPackageName();
            String primaryType = snapshot.getPrimaryTypeName().isEmpty()
                    ? fallbackClassName
                    : snapshot.getPrimaryTypeName();
            String fqcn = pkg.isEmpty() ? primaryType : (pkg + "." + primaryType);
            String reqImport = fqcn.contains(".") ? fqcn : "";
            CompletionCandidate classCandidate = new CompletionCandidate(
                    primaryType,
                    primaryType,
                    fqcn,
                    "class",
                    SuggestionKind.CLASS_TYPE,
                    0,
                    118,
                    reqImport
            );
            return Collections.singletonList(new CachedParsedClass(
                    fqcn,
                    primaryType,
                    "",
                    classCandidate,
                    Collections.emptyList()
            ));
        }

        List<CachedParsedClass> result = new ArrayList<>(extracted.size());
        for (JavaCodeAnalyzer.ParsedClassInfo cls : extracted) {
            String simpleName = cls.getSimpleName();
            String fqcn = cls.getFqcn();
            String reqImport = fqcn.contains(".") ? fqcn : "";

            CompletionCandidate classCandidate = new CompletionCandidate(
                    simpleName,
                    simpleName,
                    fqcn,
                    cls.getKindLabel(),
                    SuggestionKind.CLASS_TYPE,
                    0,
                    122,
                    reqImport
            );

            List<CompletionCandidate> members = new ArrayList<>();
            for (CodeSymbol sym : cls.getMethods()) {
                boolean hasParams = sym.getSignature() != null && !sym.getSignature().endsWith("()");
                members.add(new CompletionCandidate(
                        sym.getName(),
                        sym.getName() + "()",
                        simpleName + "." + sym.getSignature(),
                        sym.getReturnOrFieldType(),
                        SuggestionKind.METHOD,
                        hasParams ? 1 : 0,
                        204
                ));
            }
            for (CodeSymbol sym : cls.getFields()) {
                members.add(new CompletionCandidate(
                        sym.getName(),
                        sym.getName(),
                        simpleName + "." + sym.getName() + " : " + sym.getReturnOrFieldType(),
                        sym.getReturnOrFieldType(),
                        SuggestionKind.FIELD,
                        0,
                        196
                ));
            }

            result.add(new CachedParsedClass(
                    fqcn,
                    simpleName,
                    cls.getSuperClassName(),
                    classCandidate,
                    Collections.unmodifiableList(members)
            ));
        }
        return Collections.unmodifiableList(result);
    }

    private File resolveAppFilesDir(File projectRootDir) {
        File known = this.appFilesDir;
        if (known != null && known.isDirectory()) {
            return known;
        }
        if (projectRootDir == null) {
            return null;
        }
        // Walk up parent directories (e.g. <filesDir>/devbin_workspace/projects/<ProjectName> -> 3 levels up is <filesDir>)
        // Note: Do NOT check for ".gradle" here because Gradle creates a project-local ".gradle" directory inside projectRootDir!
        File cursor = projectRootDir;
        for (int i = 0; i < 6 && cursor != null; i++) {
            if (new File(cursor, "devbin_workspace").isDirectory()
                    || new File(cursor, "dependency-cache").isDirectory()
                    || new File(cursor, "gradle-home").isDirectory()
                    || new File(cursor, "home/.gradle").isDirectory()) {
                this.appFilesDir = cursor;
                return cursor;
            }
            cursor = cursor.getParentFile();
        }
        // Fallback: 3 levels up from projectRootDir
        File p1 = projectRootDir.getParentFile();
        File p2 = p1 != null ? p1.getParentFile() : null;
        File p3 = p2 != null ? p2.getParentFile() : null;
        return p3 != null ? p3 : p2;
    }

    private List<File> findGradleCachedArchivesForModule(File projectRootDir, String moduleKey) {
        if (moduleKey == null || !moduleKey.contains(":")) {
            return Collections.emptyList();
        }
        String cacheKey = (projectRootDir != null ? projectRootDir.getAbsolutePath() : "") + "|" + moduleKey;
        List<File> existing = GRADLE_CACHE_LOOKUP.get(cacheKey);
        if (existing != null && !existing.isEmpty()) {
            return existing;
        }

        String[] parts = moduleKey.split(":");
        if (parts.length < 2) {
            return Collections.emptyList();
        }
        String group = parts[0];
        String artifact = parts[1];

        List<File> found = new ArrayList<>(8);
        File resolvedFilesDir = resolveAppFilesDir(projectRootDir);
        if (resolvedFilesDir != null) {
            // 1. Check background-downloaded dependency-cache (<filesDir>/dependency-cache/<group>/<artifact>)
            File bgCacheDir = MavenArtifactCacheDownloader.getModuleCacheDir(resolvedFilesDir, group, artifact);
            if (bgCacheDir != null && bgCacheDir.isDirectory()) {
                collectArchivesRecursively(bgCacheDir, found, 12);
            }
            // Also check sibling sub-artifacts in the same group in dependency-cache
            File bgGroupDir = new File(new File(resolvedFilesDir, "dependency-cache"), group);
            if (bgGroupDir.isDirectory()) {
                File[] groupSiblings = bgGroupDir.listFiles();
                if (groupSiblings != null) {
                    for (File sibling : groupSiblings) {
                        if (found.size() >= 12) break;
                        if (sibling.isDirectory() && sibling.getName().startsWith(artifact)) {
                            collectArchivesRecursively(sibling, found, 12);
                        }
                    }
                }
            }

            // 2. Check Gradle's modules-2 cache (<filesDir>/gradle-home/caches/modules-2/files-2.1)
            File[] files21Roots = {
                    new File(resolvedFilesDir, "gradle-home/caches/modules-2/files-2.1"),
                    new File(resolvedFilesDir, "home/.gradle/caches/modules-2/files-2.1"),
                    new File(resolvedFilesDir, ".gradle/caches/modules-2/files-2.1")
            };
            String[] artifactVariants = {
                    artifact,
                    artifact + "-jvm",
                    artifact + "-android"
            };
            for (File files21 : files21Roots) {
                if (!files21.isDirectory()) continue;
                File groupDir = new File(files21, group);
                if (!groupDir.isDirectory()) continue;

                for (String variant : artifactVariants) {
                    File artifactDir = new File(groupDir, variant);
                    if (artifactDir.isDirectory()) {
                        collectArchivesRecursively(artifactDir, found, 12);
                    }
                }
                // Also inspect sibling artifacts in the same group (e.g. appcompat-resources, lifecycle-common)
                File[] groupChildren = groupDir.listFiles();
                if (groupChildren != null) {
                    for (File sibling : groupChildren) {
                        if (found.size() >= 12) break;
                        if (sibling.isDirectory() && sibling.getName().startsWith(artifact)) {
                            collectArchivesRecursively(sibling, found, 12);
                        }
                    }
                }
            }
        }

        List<File> indexed = INDEXED_ARCHIVES_BY_MODULE.get(moduleKey);
        if (indexed != null) {
            for (File f : indexed) {
                if (f != null && f.isFile() && !found.contains(f)) {
                    found.add(f);
                }
            }
        }

        if (!found.isEmpty()) {
            List<File> unmodifiable = Collections.unmodifiableList(found);
            GRADLE_CACHE_LOOKUP.put(cacheKey, unmodifiable);
            INDEXED_ARCHIVES_BY_MODULE.put(moduleKey, unmodifiable);
            return unmodifiable;
        }
        return found;
    }

    private void collectArchivesRecursively(File dir, List<File> out, int maxArchives) {
        if (dir == null || !dir.exists() || out.size() >= maxArchives) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (out.size() >= maxArchives) break;
            if (child.isDirectory()) {
                collectArchivesRecursively(child, out, maxArchives);
            } else {
                String name = child.getName().toLowerCase();
                if ((name.endsWith(".jar") || name.endsWith(".aar"))
                        && !name.endsWith("-sources.jar")
                        && !name.endsWith("-javadoc.jar")) {
                    if (!out.contains(child)) {
                        out.add(child);
                    }
                }
            }
        }
    }

    private static String readTextFile(File file, int maxBytes) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), maxBytes)];
            int read = fis.read(data);
            return read > 0 ? new String(data, 0, read, StandardCharsets.UTF_8) : "";
        } catch (Exception e) {
            return "";
        }
    }

}

