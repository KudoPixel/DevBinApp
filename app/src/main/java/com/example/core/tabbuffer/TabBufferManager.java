package com.example.core.tabbuffer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Self-contained open-tab ring and per-buffer undo/redo history manager.
 * Responsibility: Manage ordered open tabs, active tab selection, and text history stacks.
 * Zero knowledge of UI components or file storage implementation.
 */
public final class TabBufferManager {

    private static final int MAX_HISTORY_STEPS = 40;

    private final List<TabBufferItem> tabs = new ArrayList<>();
    private final Map<String, Deque<String>> undoStacks = new HashMap<>();
    private final Map<String, Deque<String>> redoStacks = new HashMap<>();
    private final Map<String, String> savedContents = new HashMap<>();
    private String activeTabId = "";

    public void clearAll() {
        tabs.clear();
        undoStacks.clear();
        redoStacks.clear();
        savedContents.clear();
        activeTabId = "";
    }

    public void openOrSelectTab(String id, String title, String extension, String initialContent) {
        String safe = initialContent != null ? initialContent : "";
        for (int i = 0; i < tabs.size(); i++) {
            TabBufferItem existing = tabs.get(i);
            if (existing.getId().equals(id)) {
                activeTabId = id;
                if (!existing.isModified() && !existing.getContent().equals(safe)) {
                    savedContents.put(id, safe);
                    tabs.set(i, existing.withContentAndCursor(
                            safe,
                            Math.min(existing.getCursorIndex(), safe.length()),
                            false
                    ));
                }
                return;
            }
        }
        TabBufferItem created = new TabBufferItem(id, title, extension, safe, 0, false);
        tabs.add(created);
        undoStacks.put(id, new ArrayDeque<String>());
        redoStacks.put(id, new ArrayDeque<String>());
        savedContents.put(id, safe);
        activeTabId = id;
    }

    public void selectTab(String id) {
        for (TabBufferItem item : tabs) {
            if (item.getId().equals(id)) {
                activeTabId = id;
                return;
            }
        }
    }

    public void closeTab(String id) {
        int indexToRemove = -1;
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).getId().equals(id)) {
                indexToRemove = i;
                break;
            }
        }
        if (indexToRemove < 0) {
            return;
        }
        tabs.remove(indexToRemove);
        undoStacks.remove(id);
        redoStacks.remove(id);
        savedContents.remove(id);

        if (activeTabId.equals(id)) {
            if (tabs.isEmpty()) {
                activeTabId = "";
            } else {
                int nextIdx = Math.min(indexToRemove, tabs.size() - 1);
                activeTabId = tabs.get(nextIdx).getId();
            }
        }
    }

    public void updateActiveBuffer(String newContent, int newCursor) {
        if (activeTabId.isEmpty()) {
            return;
        }
        String safeNew = newContent != null ? newContent : "";
        for (int i = 0; i < tabs.size(); i++) {
            TabBufferItem current = tabs.get(i);
            if (current.getId().equals(activeTabId)) {
                String existingContent = current.getContent();
                boolean textChanged = (existingContent != safeNew) && !existingContent.equals(safeNew);
                boolean isModified;
                if (textChanged) {
                    Deque<String> undo = getOrCreateStack(undoStacks, activeTabId);
                    if (undo.size() >= MAX_HISTORY_STEPS) {
                        undo.removeLast();
                    }
                    undo.push(existingContent);
                    getOrCreateStack(redoStacks, activeTabId).clear();
                    String saved = savedContents.getOrDefault(activeTabId, "");
                    isModified = (saved != safeNew) && !safeNew.equals(saved);
                } else {
                    if (current.getCursorIndex() == newCursor) {
                        return;
                    }
                    isModified = current.isModified();
                }
                tabs.set(i, current.withContentAndCursor(
                        safeNew,
                        newCursor,
                        isModified
                ));
                return;
            }
        }
    }

    public void markTabSaved(String id) {
        if (id == null || id.isEmpty()) {
            return;
        }
        for (int i = 0; i < tabs.size(); i++) {
            TabBufferItem item = tabs.get(i);
            if (item.getId().equals(id)) {
                savedContents.put(id, item.getContent());
                tabs.set(i, item.withContentAndCursor(item.getContent(), item.getCursorIndex(), false));
                return;
            }
        }
    }

    public void markAllTabsSaved() {
        for (int i = 0; i < tabs.size(); i++) {
            TabBufferItem item = tabs.get(i);
            savedContents.put(item.getId(), item.getContent());
            if (item.isModified()) {
                tabs.set(i, item.withContentAndCursor(item.getContent(), item.getCursorIndex(), false));
            }
        }
    }

    public boolean undoActive() {
        TabBufferItem current = getActiveTab();
        if (current == null) {
            return false;
        }
        Deque<String> undo = undoStacks.get(current.getId());
        if (undo == null || undo.isEmpty()) {
            return false;
        }
        String previous = undo.pop();
        getOrCreateStack(redoStacks, current.getId()).push(current.getContent());
        replaceTabContent(current.getId(), previous, Math.min(current.getCursorIndex(), previous.length()));
        return true;
    }

    public boolean redoActive() {
        TabBufferItem current = getActiveTab();
        if (current == null) {
            return false;
        }
        Deque<String> redo = redoStacks.get(current.getId());
        if (redo == null || redo.isEmpty()) {
            return false;
        }
        String next = redo.pop();
        getOrCreateStack(undoStacks, current.getId()).push(current.getContent());
        replaceTabContent(current.getId(), next, Math.min(current.getCursorIndex(), next.length()));
        return true;
    }

    public boolean canUndoActive() {
        Deque<String> undo = undoStacks.get(activeTabId);
        return undo != null && !undo.isEmpty();
    }

    public boolean canRedoActive() {
        Deque<String> redo = redoStacks.get(activeTabId);
        return redo != null && !redo.isEmpty();
    }

    public TabBufferItem getActiveTab() {
        for (TabBufferItem item : tabs) {
            if (item.getId().equals(activeTabId)) {
                return item;
            }
        }
        return null;
    }

    public String getActiveTabId() {
        return activeTabId;
    }

    public List<TabBufferItem> getTabsSnapshot() {
        return Collections.unmodifiableList(new ArrayList<>(tabs));
    }

    private void replaceTabContent(String id, String content, int cursor) {
        String safeContent = content != null ? content : "";
        String saved = savedContents.getOrDefault(id, "");
        boolean isModified = !safeContent.equals(saved);
        for (int i = 0; i < tabs.size(); i++) {
            TabBufferItem item = tabs.get(i);
            if (item.getId().equals(id)) {
                tabs.set(i, item.withContentAndCursor(safeContent, cursor, isModified));
                return;
            }
        }
    }

    private static Deque<String> getOrCreateStack(Map<String, Deque<String>> map, String key) {
        Deque<String> stack = map.get(key);
        if (stack == null) {
            stack = new ArrayDeque<>();
            map.put(key, stack);
        }
        return stack;
    }
}
