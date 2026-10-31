package com.example.core.dependencies;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Isolated Gradle Build Script Dependency Patcher Module.
 * Responsibility: Parse and mutate the dependencies { ... } block in app/build.gradle
 * when the user checks or unchecks a dependency artifact.
 */
public final class GradleDependencyFilePatcher {

    private static final Pattern DEPENDENCY_COORDINATE_PATTERN = Pattern.compile(
            "(implementation|api|compileOnly|runtimeOnly|testImplementation|androidTestImplementation|annotationProcessor)"
                    + "\\s*\\(?\\s*['\"]([a-zA-Z0-9._-]+):([a-zA-Z0-9._-]+):([^'\"]+)['\"]\\s*\\)?"
    );

    public Set<String> parseEnabledModuleKeys(String buildGradleContent) {
        if (buildGradleContent == null || buildGradleContent.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> enabled = new LinkedHashSet<>();
        Matcher matcher = DEPENDENCY_COORDINATE_PATTERN.matcher(buildGradleContent);
        while (matcher.find()) {
            String group = matcher.group(2);
            String artifact = matcher.group(3);
            if (group != null && artifact != null) {
                enabled.add(group.trim() + ":" + artifact.trim());
            }
        }
        return Collections.unmodifiableSet(enabled);
    }

    public Set<String> parseEnabledCoordinates(String buildGradleContent) {
        if (buildGradleContent == null || buildGradleContent.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> coordinates = new LinkedHashSet<>();
        Matcher matcher = DEPENDENCY_COORDINATE_PATTERN.matcher(buildGradleContent);
        while (matcher.find()) {
            String group = matcher.group(2);
            String artifact = matcher.group(3);
            String version = matcher.group(4);
            if (group != null && artifact != null && version != null) {
                coordinates.add(group.trim() + ":" + artifact.trim() + ":" + version.trim());
            }
        }
        return Collections.unmodifiableSet(coordinates);
    }

    public List<DependencyArtifactItem> parseDeclaredArtifacts(
            String buildGradleContent,
            MavenRepositorySource repository
    ) {
        if (buildGradleContent == null || buildGradleContent.isEmpty()) {
            return Collections.emptyList();
        }
        List<DependencyArtifactItem> list = new ArrayList<>();
        Matcher matcher = DEPENDENCY_COORDINATE_PATTERN.matcher(buildGradleContent);
        while (matcher.find()) {
            String scope = matcher.group(1);
            String group = matcher.group(2);
            String artifact = matcher.group(3);
            String version = matcher.group(4);
            if (group != null && artifact != null && version != null) {
                list.add(new DependencyArtifactItem(
                        group.trim(),
                        artifact.trim(),
                        version.trim(),
                        artifact.trim(),
                        "",
                        "",
                        scope != null ? scope.trim() : "implementation",
                        repository != null ? repository : MavenRepositorySource.GOOGLE_MAVEN
                ));
            }
        }
        return list;
    }

    public boolean isDependencyPresent(String buildGradleContent, DependencyArtifactItem item) {
        if (buildGradleContent == null || item == null) {
            return false;
        }
        return parseEnabledModuleKeys(buildGradleContent).contains(item.getModuleKey());
    }

    public String setDependencyChecked(
            String buildGradleContent,
            DependencyArtifactItem item,
            boolean checked
    ) {
        String source = buildGradleContent != null ? buildGradleContent : "";
        if (item == null) {
            return source;
        }
        if (checked) {
            return addOrUpdateDependency(source, item);
        } else {
            return removeDependency(source, item);
        }
    }

    public String addOrUpdateDependency(String buildGradleContent, DependencyArtifactItem item) {
        String cleaned = removeDependency(buildGradleContent, item);
        String statementLine = "    " + item.getGradleStatement();

        Pattern depBlockPattern = Pattern.compile("dependencies\\s*\\{");
        Matcher matcher = depBlockPattern.matcher(cleaned);

        if (matcher.find()) {
            int openBraceIdx = cleaned.indexOf('{', matcher.start());
            int closeBraceIdx = findMatchingClosingBrace(cleaned, openBraceIdx);
            if (closeBraceIdx > openBraceIdx) {
                String beforeClose = cleaned.substring(0, closeBraceIdx);
                String afterClose = cleaned.substring(closeBraceIdx);
                StringBuilder sb = new StringBuilder();
                sb.append(beforeClose);
                if (!beforeClose.endsWith("\n")) {
                    sb.append("\n");
                }
                sb.append(statementLine).append("\n");
                sb.append(afterClose);
                return sb.toString();
            }
        }

        StringBuilder sb = new StringBuilder(cleaned.trim());
        if (sb.length() > 0) {
            sb.append("\n\n");
        }
        sb.append("dependencies {\n")
                .append(statementLine)
                .append("\n}\n");
        return sb.toString();
    }

    public String removeDependency(String buildGradleContent, DependencyArtifactItem item) {
        if (buildGradleContent == null || buildGradleContent.isEmpty() || item == null) {
            return buildGradleContent != null ? buildGradleContent : "";
        }
        String quotedGroup = Pattern.quote(item.getGroupId());
        String quotedArtifact = Pattern.quote(item.getArtifactId());
        Pattern linePattern = Pattern.compile(
                "(?m)^[ \\t]*(?:implementation|api|compileOnly|runtimeOnly|testImplementation|androidTestImplementation|annotationProcessor)"
                        + "\\s*\\(?\\s*['\"]" + quotedGroup + ":" + quotedArtifact + ":[^'\"]+['\"]\\s*\\)?[ \\t]*\\r?\\n?"
        );
        return linePattern.matcher(buildGradleContent).replaceAll("");
    }

    private static int findMatchingClosingBrace(String text, int openBraceIndex) {
        if (openBraceIndex < 0 || openBraceIndex >= text.length()) {
            return -1;
        }
        int depth = 0;
        for (int i = openBraceIndex; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
