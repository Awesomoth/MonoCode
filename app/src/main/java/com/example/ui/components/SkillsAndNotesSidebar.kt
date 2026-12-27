package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.minis.MilestoneHandoffDraft
import com.example.domain.model.MinisCompat
import com.example.domain.model.MinisItem
import com.example.domain.model.MinisItemType
import com.example.domain.model.QuickNote
import com.example.domain.model.ScriptRunRequest
import com.example.ui.theme.LocalMonoPalette

private val SkillCategories = listOf(
    "All",
    "Saved",
    "Android",
    "Dev",
    "Productivity",
    "Creative",
    "Finance (ZA)",
    "Research",
)

@Composable
fun SkillsAndNotesSidebar(
    items: List<MinisItem>,
    notes: List<QuickNote>,
    hasActiveWorkspace: Boolean,
    selectedItem: MinisItem?,
    selectedMarkdown: String,
    hasEnvKey: (String) -> Boolean,
    onSelectItem: (MinisItem?) -> Unit,
    onToggleBookmark: (MinisItem) -> Unit,
    onInstallToWorkspace: (MinisItem) -> Unit,
    onOpenInEditor: (MinisItem, String) -> Unit,
    onBuildPrompt: (MinisItem, String) -> String,
    onPromptCopied: (String) -> Unit,
    onPrepareScriptRun: (MinisItem, String) -> Unit,
    onSaveEnvKey: (String, String) -> Unit,
    onRemoveEnvKey: (String) -> Unit,
    onSaveNote: (id: String?, title: String, body: String, linkedSlug: String?, isPinned: Boolean) -> Unit,
    onToggleNotePinned: (QuickNote) -> Unit,
    onDeleteNote: (String) -> Unit,
    onSaveNoteToWorkspace: (QuickNote) -> Unit,
    handoffDraft: MilestoneHandoffDraft? = null,
    isHandoffDialogOpen: Boolean = false,
    onOpenHandoff: () -> Unit = {},
    onSaveAndCopyHandoff: (MilestoneHandoffDraft) -> Unit = {},
    onDismissHandoff: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = LocalMonoPalette.current
    val clipboard = LocalClipboardManager.current

    var modeTab by remember { mutableIntStateOf(0) } // 0 = Skills, 1 = Workflows, 2 = Notes
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editingNote by remember { mutableStateOf<QuickNote?>(null) }
    var isCreatingNote by remember { mutableStateOf(false) }
    var keySetupEnvName by remember { mutableStateOf<String?>(null) }

    val filteredItems = remember(items, modeTab, searchQuery, selectedCategory) {
        val wantType = if (modeTab == 0) MinisItemType.SKILL else MinisItemType.CASE
        val q = searchQuery.trim().lowercase()
        items.filter { item ->
            if (item.itemType != wantType) return@filter false
            if (selectedCategory == "Saved" && !item.isBookmarked) return@filter false
            if (selectedCategory != "All" && selectedCategory != "Saved" && item.category != selectedCategory) {
                return@filter false
            }
            if (q.isEmpty()) true
            else item.title.lowercase().contains(q) ||
                item.summary.lowercase().contains(q) ||
                item.slug.lowercase().contains(q) ||
                item.category.lowercase().contains(q)
        }
    }

    val filteredNotes = remember(notes, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) notes
        else notes.filter {
            it.title.lowercase().contains(q) || it.bodyMarkdown.lowercase().contains(q)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.panelSurface)
            .padding(12.dp)
            .testTag("skills_sidebar"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = palette.accentPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "SKILLS & NOTES",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenHandoff)
                    .padding(horizontal = 8.dp)
                    .testTag("milestone_handoff_button"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Save,
                    contentDescription = "Milestone Handoff",
                    tint = palette.accentPrimary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Handoff", style = MaterialTheme.typography.labelSmall, color = palette.accentPrimary)
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        editingNote = null
                        isCreatingNote = true
                    }
                    .padding(horizontal = 8.dp)
                    .testTag("new_quick_note_button"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = "New Note",
                    tint = palette.accentPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Note", style = MaterialTheme.typography.labelSmall, color = palette.accentPrimary)
            }
        }

        // Plain-language mode switcher
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val skillCount = items.count { it.itemType == MinisItemType.SKILL }
            val caseCount = items.count { it.itemType == MinisItemType.CASE }
            FilterToggleChip("Skills ($skillCount)", modeTab == 0) { modeTab = 0 }
            FilterToggleChip("Workflows ($caseCount)", modeTab == 1) { modeTab = 1 }
            FilterToggleChip("Notes (${notes.size})", modeTab == 2) { modeTab = 2 }
        }

        MonoCompactField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = if (modeTab == 2) "Search your notes..." else "Search Android & ZA skills...",
        )

        if (modeTab != 2) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkillCategories.forEach { cat ->
                    FilterToggleChip(cat, selectedCategory == cat) { selectedCategory = cat }
                }
            }
        }

        HorizontalDivider(color = palette.borderSubtle)

        if (modeTab == 2) {
            // Simple Notepad View
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredNotes.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.abyssSurface)
                                .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "Your Simple Notepad",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textPrimary,
                            )
                            Text(
                                "Tap + Note above to jot ideas, prompts, or checklists offline—no vaults or setup needed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.textSecondary,
                            )
                        }
                    }
                } else {
                    items(filteredNotes, key = { it.id }) { note ->
                        QuickNoteCard(
                            note = note,
                            hasActiveWorkspace = hasActiveWorkspace,
                            onEdit = {
                                editingNote = note
                                isCreatingNote = true
                            },
                            onTogglePin = { onToggleNotePinned(note) },
                            onSaveToWorkspace = { onSaveNoteToWorkspace(note) },
                            onCopy = {
                                clipboard.setText(AnnotatedString("# ${note.title}\n\n${note.bodyMarkdown}"))
                                onPromptCopied(note.title)
                            },
                            onDelete = { onDeleteNote(note.id) },
                        )
                    }
                }
            }
        } else {
            // Offline Skills / Workflows Card List
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredItems.isEmpty()) {
                    item {
                        Text(
                            "No matching items found. Try clearing your search or choosing 'All'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                } else {
                    items(filteredItems, key = { it.id }) { item ->
                        MinisItemCard(
                            item = item,
                            onOpen = { onSelectItem(item) },
                            onToggleBookmark = { onToggleBookmark(item) },
                        )
                    }
                }
            }
        }
    }

    // Readable Skill/Workflow Detail Reader Dialog
    if (selectedItem != null) {
        MinisReaderDialog(
            item = selectedItem,
            markdown = selectedMarkdown,
            hasActiveWorkspace = hasActiveWorkspace,
            hasEnvKey = hasEnvKey,
            onDismiss = { onSelectItem(null) },
            onToggleBookmark = { onToggleBookmark(selectedItem) },
            onInstallToWorkspace = { onInstallToWorkspace(selectedItem) },
            onOpenInEditor = { onOpenInEditor(selectedItem, selectedMarkdown) },
            onCopyPrompt = {
                val prompt = onBuildPrompt(selectedItem, selectedMarkdown)
                clipboard.setText(AnnotatedString(prompt))
                onPromptCopied(selectedItem.title)
            },
            onCreateNoteFromItem = {
                onSelectItem(null)
                editingNote = QuickNote(
                    id = "",
                    title = "Notes: ${selectedItem.title}",
                    bodyMarkdown = "Saved from ${selectedItem.slug}\n\n- Goal: \n- Next step: ",
                    linkedSkillSlug = selectedItem.slug,
                )
                isCreatingNote = true
            },
            onRunScript = { scriptPath -> onPrepareScriptRun(selectedItem, scriptPath) },
            onConfigureKey = { envName -> keySetupEnvName = envName },
        )
    }

    // Simple Note Editor Dialog
    if (isCreatingNote) {
        QuickNoteEditorDialog(
            initialNote = editingNote,
            onDismiss = {
                isCreatingNote = false
                editingNote = null
            },
            onSave = { title, body, pinned ->
                val existingId = editingNote?.id?.takeIf { it.isNotBlank() }
                onSaveNote(existingId, title, body, editingNote?.linkedSkillSlug, pinned)
                isCreatingNote = false
                editingNote = null
            },
        )
    }

    // Milestone Handoff Dialog
    if (isHandoffDialogOpen) {
        MilestoneHandoffDialog(
            initialDraft = handoffDraft ?: MilestoneHandoffDraft(),
            onDismiss = onDismissHandoff,
            onSaveAndCopy = onSaveAndCopyHandoff,
        )
    }

    // Encrypted Env Key Dialog
    keySetupEnvName?.let { envName ->
        SkillEnvKeyDialog(
            envVarName = envName,
            alreadySaved = hasEnvKey(envName),
            onSave = { value ->
                onSaveEnvKey(envName, value)
                keySetupEnvName = null
            },
            onRemove = {
                onRemoveEnvKey(envName)
                keySetupEnvName = null
            },
            onDismiss = { keySetupEnvName = null },
        )
    }
}

@Composable
private fun MinisItemCard(
    item: MinisItem,
    onOpen: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    val palette = LocalMonoPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.abyssSurface)
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(10.dp)
            .testTag("minis_card_${item.slug}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.category} · ${item.compat.label}" +
                        (if (item.isInstalled) " · Saved in project" else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.compat == MinisCompat.ZA_ADAPTED || item.isInstalled) {
                        palette.accentPrimary
                    } else {
                        palette.textMuted
                    },
                )
            }
            IconButton(
                onClick = onToggleBookmark,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = if (item.isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (item.isBookmarked) "Remove ${item.title} from saved" else "Save ${item.title}",
                    tint = if (item.isBookmarked) palette.accentPrimary else palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = item.summary,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickNoteCard(
    note: QuickNote,
    hasActiveWorkspace: Boolean,
    onEdit: () -> Unit,
    onTogglePin: () -> Unit,
    onSaveToWorkspace: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalMonoPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.abyssSurface)
            .border(1.dp, if (note.isPinned) palette.accentPrimary.copy(alpha = 0.5f) else palette.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onEdit)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = note.title,
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onTogglePin, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    Icons.Outlined.PushPin,
                    contentDescription = if (note.isPinned) "Unpin note" else "Pin note",
                    tint = if (note.isPinned) palette.accentPrimary else palette.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (note.bodyMarkdown.isNotBlank()) {
            Text(
                text = note.bodyMarkdown,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MonoActionChip("Edit", onClick = onEdit)
            MonoActionChip("Copy", onClick = onCopy)
            if (hasActiveWorkspace) {
                MonoActionChip("Save File", onClick = onSaveToWorkspace)
            }
            MonoActionChip("Delete", onClick = onDelete)
        }
    }
}

@Composable
private fun MinisReaderDialog(
    item: MinisItem,
    markdown: String,
    hasActiveWorkspace: Boolean,
    hasEnvKey: (String) -> Boolean,
    onDismiss: () -> Unit,
    onToggleBookmark: () -> Unit,
    onInstallToWorkspace: () -> Unit,
    onOpenInEditor: () -> Unit,
    onCopyPrompt: () -> Unit,
    onCreateNoteFromItem: () -> Unit,
    onRunScript: (String) -> Unit,
    onConfigureKey: (String) -> Unit,
) {
    val palette = LocalMonoPalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(0.94f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.voidBackground)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp)),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panelSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "${item.category} · ${item.compat.label} · ${item.sourceRepo}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
                IconButton(onClick = onToggleBookmark, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        if (item.isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (item.isBookmarked) "Remove bookmark" else "Bookmark item",
                        tint = if (item.isBookmarked) palette.accentPrimary else palette.textSecondary,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close reader", tint = palette.textSecondary)
                }
            }
            HorizontalDivider(color = palette.borderSubtle)

            // Big friendly action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.abyssSurface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReaderActionPill("Copy AI Prompt", Icons.Outlined.ContentCopy, onCopyPrompt)
                ReaderActionPill(
                    label = if (hasActiveWorkspace) "Save to Project" else "Save (Open Project)",
                    icon = Icons.Outlined.Download,
                    onClick = onInstallToWorkspace,
                )
                ReaderActionPill("Take Note", Icons.Outlined.Add, onCreateNoteFromItem)
                ReaderActionPill("Raw View", Icons.Outlined.Edit, onOpenInEditor)
            }

            if (item.requiredEnvVars.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.panelSurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(14.dp))
                    Text("Keys:", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                    item.requiredEnvVars.forEach { envName ->
                        val saved = hasEnvKey(envName)
                        MonoActionChip(if (saved) "$envName ✓" else "Set $envName") { onConfigureKey(envName) }
                    }
                }
            }

            if (item.scripts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.panelSurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(14.dp))
                    Text("Scripts:", style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
                    item.scripts.forEach { scriptPath ->
                        val name = scriptPath.substringAfterLast('/')
                        MonoActionChip("Run $name") { onRunScript(scriptPath) }
                    }
                }
            }

            HorizontalDivider(color = palette.borderSubtle)

            MarkdownPreviewPane(
                markdownText = markdown.ifBlank { "Loading…" },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ReaderActionPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.elevatedSurface)
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textPrimary)
    }
}

@Composable
private fun QuickNoteEditorDialog(
    initialNote: QuickNote?,
    onDismiss: () -> Unit,
    onSave: (title: String, body: String, pinned: Boolean) -> Unit,
) {
    val palette = LocalMonoPalette.current
    var title by remember(initialNote) { mutableStateOf(initialNote?.title.orEmpty()) }
    var body by remember(initialNote) { mutableStateOf(initialNote?.bodyMarkdown.orEmpty()) }
    var pinned by remember(initialNote) { mutableStateOf(initialNote?.isPinned ?: false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(0.92f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.voidBackground)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initialNote?.id.isNullOrBlank()) "New Note" else "Edit Note",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { pinned = !pinned }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = if (pinned) "Unpin note" else "Pin note",
                        tint = if (pinned) palette.accentPrimary else palette.textMuted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel", tint = palette.textSecondary)
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedBorderColor = palette.accentPrimary,
                    unfocusedBorderColor = palette.borderSubtle,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Write freely (plain text or Markdown)…") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedBorderColor = palette.accentPrimary,
                    unfocusedBorderColor = palette.borderSubtle,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = palette.textSecondary)
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { onSave(title, body, pinned) }) {
                    Icon(Icons.Outlined.Save, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save Note", color = palette.accentPrimary)
                }
            }
        }
    }
}

@Composable
private fun SkillEnvKeyDialog(
    envVarName: String,
    alreadySaved: Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalMonoPalette.current
    var secretValue by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.panelSurface,
        title = { Text("Encrypted Key: $envVarName", color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Stored encrypted on your phone using Android KeyStore AES-256-GCM. Never uploaded or shared.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                OutlinedTextField(
                    value = secretValue,
                    onValueChange = { secretValue = it },
                    placeholder = { Text(if (alreadySaved) "Enter new value to replace" else "Paste key value") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedBorderColor = palette.accentPrimary,
                        unfocusedBorderColor = palette.borderSubtle,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (secretValue.isNotBlank()) onSave(secretValue) }) {
                Text("Encrypt & Save", color = palette.accentPrimary)
            }
        },
        dismissButton = {
            Row {
                if (alreadySaved) {
                    TextButton(onClick = onRemove) {
                        Icon(Icons.Outlined.Delete, contentDescription = null, tint = palette.diagnosticError, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove", color = palette.diagnosticError)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        },
    )
}

@Composable
private fun MilestoneHandoffDialog(
    initialDraft: MilestoneHandoffDraft,
    onDismiss: () -> Unit,
    onSaveAndCopy: (MilestoneHandoffDraft) -> Unit,
) {
    val palette = LocalMonoPalette.current
    var goal by remember(initialDraft) { mutableStateOf(initialDraft.goal) }
    var branch by remember(initialDraft) { mutableStateOf(initialDraft.branchOrCommit) }
    var done by remember(initialDraft) { mutableStateOf(initialDraft.done.joinToString("\n")) }
    var decisions by remember(initialDraft) { mutableStateOf(initialDraft.keyDecisions.joinToString("\n")) }
    var blockers by remember(initialDraft) { mutableStateOf(initialDraft.openBlockers) }
    var nextStep by remember(initialDraft) { mutableStateOf(initialDraft.nextStep) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(0.94f)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.voidBackground)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Milestone Handoff",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                    )
                    Text(
                        "Saves STATE.md to the workspace root and copies a prompt for the next agent.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.Close, contentDescription = "Cancel handoff", tint = palette.textSecondary)
                }
            }
            HorizontalDivider(color = palette.borderSubtle)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HandoffField(
                    label = "Goal",
                    value = goal,
                    onValueChange = { goal = it },
                    placeholder = "What this project/milestone is trying to finish",
                    modifier = Modifier.testTag("handoff_goal_input"),
                )
                HandoffField(
                    label = "Branch / Commit",
                    value = branch,
                    onValueChange = { branch = it },
                    placeholder = "e.g. main @ abc123 or None",
                )
                HandoffField(
                    label = "Done (one item per line)",
                    value = done,
                    onValueChange = { done = it },
                    placeholder = "Completed work",
                    singleLine = false,
                )
                HandoffField(
                    label = "Key Decisions (one item per line)",
                    value = decisions,
                    onValueChange = { decisions = it },
                    placeholder = "Decisions worth preserving",
                    singleLine = false,
                )
                HandoffField(
                    label = "Open Blockers",
                    value = blockers,
                    onValueChange = { blockers = it },
                    placeholder = "None",
                    singleLine = false,
                )
                HandoffField(
                    label = "Next Step",
                    value = nextStep,
                    onValueChange = { nextStep = it },
                    placeholder = "First action for the next session",
                    singleLine = false,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = palette.textSecondary)
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = {
                        onSaveAndCopy(
                            MilestoneHandoffDraft(
                                goal = goal.trim(),
                                branchOrCommit = branch.trim(),
                                done = done.lines().map { it.trim() }.filter { it.isNotEmpty() },
                                keyDecisions = decisions.lines().map { it.trim() }.filter { it.isNotEmpty() },
                                openBlockers = blockers.trim(),
                                nextStep = nextStep.trim(),
                            )
                        )
                    },
                    modifier = Modifier.testTag("handoff_save_copy_button"),
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save STATE.md & Copy Prompt", color = palette.accentPrimary)
                }
            }
        }
    }
}

@Composable
private fun HandoffField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMonoPalette.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder, color = palette.textMuted) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        maxLines = if (singleLine) 1 else 5,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedBorderColor = palette.accentPrimary,
            unfocusedBorderColor = palette.borderSubtle,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun ScriptRunConfirmDialog(
    request: ScriptRunRequest?,
    onConfirm: (ScriptRunRequest) -> Unit,
    onDismiss: () -> Unit,
) {
    if (request == null) return
    val palette = LocalMonoPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.panelSurface,
        title = { Text("Run Script in Terminal?", color = palette.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "From: ${request.itemTitle}\nReview the exact command before running it:",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.abyssSurface)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                ) {
                    Text(request.shellCommand, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
                }
                if (request.missingTools.isNotEmpty()) {
                    Text(
                        "Missing tool(s) detected: ${request.missingTools.joinToString(", ")}. Install in Termux first if needed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.diagnosticWarning,
                    )
                }
                if (request.requiredEnvVars.isNotEmpty()) {
                    Text(
                        "Optional env vars referenced: ${request.requiredEnvVars.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(request) }) {
                Text("Run in Shell", color = palette.accentPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
    )
}
