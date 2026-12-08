package com.example.core.completion;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Pure-Java JVM .class bytecode parser (0xCAFEBABE format).
 * Responsibility: Extract public classes, interfaces, enums, annotations, methods, fields,
 * parameter types, return types, and superclass hierarchy directly from .jar and .aar archives
 * without loading arbitrary bytecode into the host VM.
 */
public final class BytecodeClassFileExtractor {

    private static final int JAVA_CLASS_MAGIC = 0xCAFEBABE;

    private static final int ACC_PUBLIC = 0x0001;
    private static final int ACC_STATIC = 0x0008;
    private static final int ACC_FINAL = 0x0010;
    private static final int ACC_INTERFACE = 0x0200;
    private static final int ACC_ABSTRACT = 0x0400;
    private static final int ACC_SYNTHETIC = 0x1000;
    private static final int ACC_ANNOTATION = 0x2000;
    private static final int ACC_ENUM = 0x4000;
    private static final int ACC_BRIDGE = 0x0040;
    private static final int ACC_MODULE = 0x8000;

    public static final class ExtractedMember {
        public final String name;
        public final String returnOrFieldType;
        public final List<String> parameterTypes;
        public final List<String> parameterNames;
        public final boolean isVarArgs;
        public final boolean isMethod;
        public final boolean isStatic;
        public final boolean isFinal;

        public ExtractedMember(
                String name,
                String returnOrFieldType,
                List<String> parameterTypes,
                boolean isMethod,
                boolean isStatic,
                boolean isFinal
        ) {
            this(name, returnOrFieldType, parameterTypes, Collections.emptyList(), false, isMethod, isStatic, isFinal);
        }

        private ExtractedMember(String name, String returnOrFieldType, List<String> parameterTypes,
                                List<String> parameterNames, boolean isVarArgs, boolean isMethod,
                                boolean isStatic, boolean isFinal) {
            this.name = name;
            this.returnOrFieldType = returnOrFieldType;
            this.parameterNames = parameterNames;
            this.isVarArgs = isVarArgs;
            this.parameterTypes = parameterTypes;
            this.isMethod = isMethod;
            this.isStatic = isStatic;
            this.isFinal = isFinal;
        }
    }

    public static final class ExtractedClassInfo {
        public final String fqcn;
        public final String simpleName;
        public final String nestedSimpleName;
        public final String superClassFqcn;
        public final String kindLabel;
        public final boolean isPublic;
        public final List<ExtractedMember> members;

        public ExtractedClassInfo(
                String fqcn,
                String simpleName,
                String nestedSimpleName,
                String superClassFqcn,
                String kindLabel,
                boolean isPublic,
                List<ExtractedMember> members
        ) {
            this.fqcn = fqcn;
            this.simpleName = simpleName;
            this.nestedSimpleName = nestedSimpleName;
            this.superClassFqcn = superClassFqcn;
            this.kindLabel = kindLabel;
            this.isPublic = isPublic;
            this.members = members;
        }
    }

    /**
     * Scans a .jar or .aar file and extracts all public class metadata and public methods/fields.
     */
    public List<ExtractedClassInfo> extractFromArchive(File archiveFile, int maxClasses) {
        if (archiveFile == null || !archiveFile.isFile()) {
            return Collections.emptyList();
        }
        String lowerName = archiveFile.getName().toLowerCase();
        List<ExtractedClassInfo> results = new ArrayList<>();

        try (FileInputStream fis = new FileInputStream(archiveFile);
             ZipInputStream zis = new ZipInputStream(fis)) {
            if (lowerName.endsWith(".aar")) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String entryName = entry.getName();
                    if (!entry.isDirectory() && ("classes.jar".equals(entryName) || entryName.endsWith(".jar"))) {
                        byte[] nestedJarBytes = readEntryBytes(zis);
                        if (nestedJarBytes.length > 0) {
                            try (ZipInputStream nestedJar = new ZipInputStream(new ByteArrayInputStream(nestedJarBytes))) {
                                readClassesFromZipStream(nestedJar, results, maxClasses);
                            }
                        }
                        if (results.size() >= maxClasses) {
                            break;
                        }
                    }
                }
            } else if (lowerName.endsWith(".jar")) {
                readClassesFromZipStream(zis, results, maxClasses);
            }
        } catch (Exception ignored) {
        }
        return results;
    }

    private void readClassesFromZipStream(
            ZipInputStream zis,
            List<ExtractedClassInfo> out,
            int maxClasses
    ) throws IOException {
        ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
            if (out.size() >= maxClasses) {
                break;
            }
            String name = entry.getName();
            if (entry.isDirectory()
                    || !name.endsWith(".class")
                    || name.startsWith("META-INF/")
                    || name.equals("module-info.class")
                    || name.endsWith("/module-info.class")
                    || name.equals("package-info.class")
                    || name.endsWith("/package-info.class")
                    || name.equals("R.class")
                    || name.endsWith("/R.class")
                    || name.startsWith("R$")
                    || name.contains("/R$")
                    || name.endsWith("/BuildConfig.class")) {
                continue;
            }
            // Skip anonymous or synthetic inner classes like Foo$1.class or Foo$$ExternalSyntheticLambda0.class
            if (name.contains("$")) {
                int dollarIdx = name.lastIndexOf('$');
                if (dollarIdx + 1 < name.length() && Character.isDigit(name.charAt(dollarIdx + 1))) {
                    continue;
                }
                if (name.contains("$$") || name.contains("$Companion") || name.contains("$WhenMappings") || name.contains("$DefaultImpls")) {
                    continue;
                }
            }
            try {
                byte[] classBytes = readEntryBytes(zis);
                if (classBytes.length > 0) {
                    ExtractedClassInfo info = parseClassStream(new ByteArrayInputStream(classBytes));
                    if (info != null && info.isPublic && !info.simpleName.isEmpty()) {
                        out.add(info);
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static byte[] readEntryBytes(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(4096);
        byte[] buf = new byte[4096];
        int read;
        while ((read = in.read(buf)) != -1) {
            bos.write(buf, 0, read);
        }
        return bos.toByteArray();
    }

    public ExtractedClassInfo parseClassStream(InputStream in) throws IOException {
        DataInputStream dis = new DataInputStream(in);
        int magic = dis.readInt();
        if (magic != JAVA_CLASS_MAGIC) {
            return null;
        }
        dis.readUnsignedShort(); // minor_version
        dis.readUnsignedShort(); // major_version

        int cpCount = dis.readUnsignedShort();
        String[] utf8Pool = new String[cpCount];
        int[] classNameIndices = new int[cpCount];

        for (int i = 1; i < cpCount; i++) {
            int tag = dis.readUnsignedByte();
            switch (tag) {
                case 1: // CONSTANT_Utf8
                    utf8Pool[i] = dis.readUTF();
                    break;
                case 7: // CONSTANT_Class
                    classNameIndices[i] = dis.readUnsignedShort();
                    break;
                case 8: // CONSTANT_String
                case 16: // CONSTANT_MethodType
                case 19: // CONSTANT_Module
                case 20: // CONSTANT_Package
                    skipFully(dis, 2);
                    break;
                case 3: // CONSTANT_Integer
                case 4: // CONSTANT_Float
                case 9: // CONSTANT_Fieldref
                case 10: // CONSTANT_Methodref
                case 11: // CONSTANT_InterfaceMethodref
                case 12: // CONSTANT_NameAndType
                case 17: // CONSTANT_Dynamic
                case 18: // CONSTANT_InvokeDynamic
                    skipFully(dis, 4);
                    break;
                case 5: // CONSTANT_Long
                case 6: // CONSTANT_Double
                    skipFully(dis, 8);
                    i++; // 8-byte constants take 2 pool slots
                    break;
                case 15: // CONSTANT_MethodHandle
                    skipFully(dis, 3);
                    break;
                default:
                    return null;
            }
        }

        int accessFlags = dis.readUnsignedShort();
        int thisClassIdx = dis.readUnsignedShort();
        int superClassIdx = dis.readUnsignedShort();

        boolean isPublic = (accessFlags & ACC_PUBLIC) != 0
                && (accessFlags & ACC_SYNTHETIC) == 0
                && (accessFlags & ACC_MODULE) == 0;
        if (!isPublic) {
            return null;
        }

        String internalName = resolveClassName(thisClassIdx, classNameIndices, utf8Pool);
        if (internalName == null || internalName.isEmpty()) {
            return null;
        }
        // Skip internal/impl packages if marked synthetic or package-private inner
        int lastSlash = internalName.lastIndexOf('/');
        String rawClassPart = lastSlash >= 0 ? internalName.substring(lastSlash + 1) : internalName;
        String nestedSimpleName = rawClassPart.replace('$', '.');
        String fqcn = internalName.replace('/', '.').replace('$', '.');
        int lastDot = fqcn.lastIndexOf('.');
        String simpleName = lastDot >= 0 ? fqcn.substring(lastDot + 1) : fqcn;

        String superInternal = resolveClassName(superClassIdx, classNameIndices, utf8Pool);
        String superFqcn = superInternal != null ? superInternal.replace('/', '.').replace('$', '.') : "java.lang.Object";

        String kindLabel;
        if ((accessFlags & ACC_ANNOTATION) != 0) {
            kindLabel = "annotation";
        } else if ((accessFlags & ACC_ENUM) != 0) {
            kindLabel = "enum";
        } else if ((accessFlags & ACC_INTERFACE) != 0) {
            kindLabel = "interface";
        } else if ((accessFlags & ACC_ABSTRACT) != 0) {
            kindLabel = "abstract class";
        } else {
            kindLabel = "class";
        }

        int interfacesCount = dis.readUnsignedShort();
        skipFully(dis, interfacesCount * 2);

        List<ExtractedMember> members = new ArrayList<>();

        // Parse fields
        int fieldsCount = dis.readUnsignedShort();
        for (int f = 0; f < fieldsCount; f++) {
            int fFlags = dis.readUnsignedShort();
            int fNameIdx = dis.readUnsignedShort();
            int fDescIdx = dis.readUnsignedShort();
            skipAttributes(dis);

            if ((fFlags & ACC_PUBLIC) != 0 && (fFlags & ACC_SYNTHETIC) == 0) {
                String fName = safeUtf8(fNameIdx, utf8Pool);
                String fDesc = safeUtf8(fDescIdx, utf8Pool);
                if (!fName.isEmpty() && !fName.contains("$")) {
                    String fType = parseFieldDescriptor(fDesc);
                    members.add(new ExtractedMember(
                            fName,
                            fType,
                            Collections.emptyList(),
                            false,
                            (fFlags & ACC_STATIC) != 0,
                            (fFlags & ACC_FINAL) != 0
                    ));
                }
            }
        }

        // Parse methods
        int methodsCount = dis.readUnsignedShort();
        for (int m = 0; m < methodsCount; m++) {
            int mFlags = dis.readUnsignedShort();
            int mNameIdx = dis.readUnsignedShort();
            int mDescIdx = dis.readUnsignedShort();
            List<String> parameterNames = readMethodParameterNames(dis, utf8Pool);

            if ((mFlags & ACC_PUBLIC) != 0
                    && (mFlags & ACC_SYNTHETIC) == 0
                    && (mFlags & ACC_BRIDGE) == 0) {
                String mName = safeUtf8(mNameIdx, utf8Pool);
                String mDesc = safeUtf8(mDescIdx, utf8Pool);
                if (!mName.isEmpty() && !mName.equals("<clinit>") && !mName.equals("<init>") && !mName.contains("$")) {
                    MethodDescriptorParsed parsed = parseMethodDescriptor(mDesc);
                    members.add(new ExtractedMember(
                            mName,
                            parsed.returnType,
                            parsed.paramTypes,
                            parameterNames.size() == parsed.paramTypes.size() ? parameterNames : Collections.emptyList(),
                            (mFlags & 0x0080) != 0,
                            true,
                            (mFlags & ACC_STATIC) != 0,
                            (mFlags & ACC_FINAL) != 0
                    ));
                }
            }
        }

        return new ExtractedClassInfo(fqcn, simpleName, nestedSimpleName, superFqcn, kindLabel, true, members);
    }

    private static void skipFully(DataInputStream dis, int totalBytes) throws IOException {
        int remaining = totalBytes;
        while (remaining > 0) {
            int skipped = dis.skipBytes(remaining);
            if (skipped <= 0) {
                if (dis.read() < 0) {
                    break;
                }
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private static List<String> readMethodParameterNames(DataInputStream dis, String[] pool) throws IOException {
        List<String> names = Collections.emptyList();
        int attrCount = dis.readUnsignedShort();
        for (int a=0; a<attrCount; a++) {
            String kind = safeUtf8(dis.readUnsignedShort(), pool);
            int length = dis.readInt();
            if (length < 0) throw new IOException("Invalid attribute length");
            if ("MethodParameters".equals(kind) && length >= 1 && length <= 1021) {
                int count = dis.readUnsignedByte();
                int remaining = length - 1;
                if (remaining == count * 4) {
                    names = new ArrayList<>(count);
                    for (int i=0; i<count; i++) {
                        names.add(safeUtf8(dis.readUnsignedShort(), pool));
                        dis.readUnsignedShort();
                    }
                } else skipFully(dis, remaining);
            } else skipFully(dis, length);
        }
        return names;
    }

    private static void skipAttributes(DataInputStream dis) throws IOException {
        int attrCount = dis.readUnsignedShort();
        for (int a = 0; a < attrCount; a++) {
            skipFully(dis, 2); // attribute_name_index
            int len = dis.readInt();
            skipFully(dis, len);
        }
    }

    private static String resolveClassName(int classIdx, int[] classNameIndices, String[] utf8Pool) {
        if (classIdx <= 0 || classIdx >= classNameIndices.length) {
            return null;
        }
        int utfIdx = classNameIndices[classIdx];
        return safeUtf8(utfIdx, utf8Pool);
    }

    private static String safeUtf8(int idx, String[] utf8Pool) {
        if (idx <= 0 || idx >= utf8Pool.length) {
            return "";
        }
        String val = utf8Pool[idx];
        return val != null ? val : "";
    }

    public static String parseFieldDescriptor(String desc) {
        if (desc == null || desc.isEmpty()) {
            return "Object";
        }
        return parseSingleType(desc, new int[]{0});
    }

    private static final class MethodDescriptorParsed {
        final List<String> paramTypes;
        final String returnType;

        MethodDescriptorParsed(List<String> paramTypes, String returnType) {
            this.paramTypes = paramTypes;
            this.returnType = returnType;
        }
    }

    private static MethodDescriptorParsed parseMethodDescriptor(String desc) {
        if (desc == null || !desc.startsWith("(")) {
            return new MethodDescriptorParsed(Collections.emptyList(), "void");
        }
        List<String> params = new ArrayList<>(4);
        int[] pos = new int[]{1};
        while (pos[0] < desc.length() && desc.charAt(pos[0]) != ')') {
            params.add(parseSingleType(desc, pos));
        }
        if (pos[0] < desc.length() && desc.charAt(pos[0]) == ')') {
            pos[0]++;
        }
        String returnType = pos[0] < desc.length() ? parseSingleType(desc, pos) : "void";
        return new MethodDescriptorParsed(params, returnType);
    }

    private static String parseSingleType(String desc, int[] pos) {
        int arrayDims = 0;
        while (pos[0] < desc.length() && desc.charAt(pos[0]) == '[') {
            arrayDims++;
            pos[0]++;
        }
        if (pos[0] >= desc.length()) {
            return "Object";
        }
        char c = desc.charAt(pos[0]++);
        String base;
        switch (c) {
            case 'B':
                base = "byte";
                break;
            case 'C':
                base = "char";
                break;
            case 'D':
                base = "double";
                break;
            case 'F':
                base = "float";
                break;
            case 'I':
                base = "int";
                break;
            case 'J':
                base = "long";
                break;
            case 'S':
                base = "short";
                break;
            case 'Z':
                base = "boolean";
                break;
            case 'V':
                base = "void";
                break;
            case 'L': {
                int semi = desc.indexOf(';', pos[0]);
                if (semi < 0) {
                    base = desc.substring(pos[0]);
                    pos[0] = desc.length();
                } else {
                    String internal = desc.substring(pos[0], semi);
                    pos[0] = semi + 1;
                    int lastSlash = Math.max(internal.lastIndexOf('/'), internal.lastIndexOf('$'));
                    base = lastSlash >= 0 ? internal.substring(lastSlash + 1) : internal;
                }
                break;
            }
            default:
                base = "Object";
                break;
        }
        if (arrayDims == 0) {
            return base;
        }
        StringBuilder sb = new StringBuilder(base.length() + arrayDims * 2);
        sb.append(base);
        for (int i = 0; i < arrayDims; i++) {
            sb.append("[]");
        }
        return sb.toString();
    }
}

