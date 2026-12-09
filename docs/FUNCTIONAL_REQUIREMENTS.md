# Link Manager 2.0 Functional Requirements

## Session lifecycle

### Startup and recovery

- Use `session.xml` in the program directory by default. Let users select a different session file. Validate the selection and remember its path for subsequent launches once it opens successfully.
- Secure exclusive access to the configured session before loading it or offering interruption recovery. If exclusive access fails, skip recovery and enter the startup error flow.
- If a complete recovery copy is available after an interruption, ask the user whether to recover it. If the user accepts, open a Windows Save As dialog to choose the destination and file name. Confirm before replacing an existing file and honor session locks. Open the recovered session and remember its path only after the save succeeds. If the user cancels the dialog or the save fails, keep the recovery copy available and return to the recovery prompt. If the user declines recovery, discard the recovery copy, load the last configured session from its remembered path, and use the startup error flow if it cannot load.
- Validate the configured session on every startup, including when the user has replaced the local file manually. A valid 1.0 session follows the legacy conversion flow.
- If the configured session cannot load, report its path and the reason. Offer **Open Existing File** or **Cancel**. Open applies the usual exclusive-access, validation and legacy conversion rules to the selected file. Remember its path only after it opens successfully. A canceled picker or failed selection returns to the error choices with settings intact. **Cancel** in the error flow aborts startup. Preserve the affected file.
- If the effective setting is `startup=default` and `session.xml` is missing from the program directory, offer **Create New Session**, **Import Existing Session**, or **Cancel**. Create saves and opens a session with one empty tab at the local default path and keeps `startup=default`. Import opens the standard Windows file picker to browse for a session. Apply the usual exclusive access, validation, and legacy conversion checks. Remember the absolute path of the session actually opened in `link-manager.ini` only after it opens successfully. If the picker is canceled or the chosen file fails to open, return to the choices with settings intact. A failed creation also returns to the choices with settings intact. Cancel from the startup prompt aborts startup.

### Exclusive session access

- Require OS-enforced exclusive access to the actual session file before loading it and hold it while the session is active, including across saves. Block other programs from opening the active file for reading, writing, or replacement. Apply the same rule to every storage medium and to recovered sessions. If exclusive access cannot be secured, show an error. For **Open**, keep the current session and its pending edits.
- Release the lock when the user successfully switches sessions or exits. After an interruption, allow a new instance to open the session once the previous instance has ended.

### Saving and pending edits

- While the active session has pending edits, each instance periodically captures its own recoverable copy in the program directory. Capturing a recovery copy leaves the saved session file and its configured path intact. A successful normal save or a completed action that discards pending edits makes the superseded recovery copy ineligible for recovery. Successful recovery retires the consumed copy at its origin so later instances starting there skip that prompt.

- Save enough information to restore the session as last saved. Store tab order, each tab's name and active sort mode, and the manual order of links and section headers in each tab. Store each link's name, target type, and target. Store each section's name and type (`section`).

- Provide a **Save** option in the **File** menu and retain the `Ctrl+S` shortcut. Both open a confirmation prompt before writing pending session edits to the session file.
- If the user confirms, save the edits. If the user cancels, keep the edits pending in memory and leave the session file unchanged. Require explicit confirmation for every save of pending edits.
- A write denied before mutation preserves the prior bytes. If a save fails after mutation, preserve the pending edits and durable rollback data. If no commit completed, restore and verify the exact previous bytes before reopening the affected file. If rollback is blocked or the original journal is unavailable, report the error and use **Open Existing File** or **Cancel** at startup. Let the user select the last known saved session if it can be validated and opened exclusively.
- If edits are pending when the user selects **New**, **Open**, or **Exit**, offer **Save**, **Discard**, and **Cancel**. **Save** continues after the edits are successfully saved. **Discard** continues without saving the edits. **Cancel** or a failed save stops the requested action. If New or Open is canceled or fails after choosing Discard, keep the current session and its pending edits.

### Opening a legacy session

- When a user opens a session generated by Link Manager 1.0, display this confirmation before conversion.

  > This session file was generated by a legacy version of Link Manager and must be converted to the latest format before it can be opened. Would you like to convert it now?

- If the user confirms, convert the session to the 2.0 format and open it. Preserve tab order and the order, names, and targets of converted links. Convert legacy separators (`sep`) to sections. Put retained links before the first legacy separator, or all retained links in a tab with no separators, in a default section.
- Skip entries with legacy `CUSTOM_VAR` targets. After successful conversion, if any entries were skipped, show a single popup listing each skipped entry by tab and link name and explaining that legacy `CUSTOM_VAR` targets are unsupported. If a conversion skips every link in a tab, retain the tab.
- If the user cancels, leave the current session and the legacy file intact.
- Use a separate 2.0 file for the converted session so the original remains available.

## Link types

| Type | Behavior |
| --- | --- |
| PATH | Open a Windows path to a file, folder, network share, executable, or existing Windows shortcut through Windows Shell. |
| WEB | Open an HTTP or HTTPS address in the default browser. Dispatch selected addresses in visible batch order. The browser controls tab or window placement. |
| APP | Launch an executable directly with optional arguments and a working directory. |
| CMD | Run a Windows Command Prompt command. CMD entries in a Run batch execute in visible order in one console. Show the output and pause once after the final command so the user can review it. |

## Batch launch

- Run selected launchable links in the order shown in the link pane, continuing if an individual launch fails.
- Track launch status where the operating system or target provides a reliable signal. If the same link is still launching or is known to be running, skip the duplicate launch and report its status in the notification pane. Allow relaunch when the tracked activity ends or its status cannot be determined.
- Track launch status per link entry. Distinct links can run even when they share a target.
- Record errors the application can detect in the log file when the configured log level permits them.

## Organizing tabs, sections, and links

### Adding, renaming, and moving items

- Make **Add Link**, **Add Tab**, **Rename Link**, **Rename Tab**, **Edit Link Target**, and **Move to Tab** available through the main **Edit** menu and relevant right-click menus when they apply.
- In each tab, show only the link name in each link row. If link rows use checkboxes for selection, users must be able to toggle them. Right-click a link and choose **Edit Link Target** to open a dialog prefilled with its current target. Users can apply the edit or cancel and keep the current target.
- In both menus, show **Edit Link Target** only for a single link and **Move to Tab** only for a link selection with an available destination tab. Hide both actions for section selections and when no link is selected.
- On a link, offer **Add Link**, **Rename Link**, and the applicable target editing and move actions. On empty space in the link list, offer **Add Link** for the current tab. On a tab, offer **Add Tab** and **Rename Tab**. Right-click menus use the clicked item and applicable selection.
- **Add Link** and **Add Section** insert immediately after the focused entry in the current tab, or append to the tab when no entry has focus. A new link stays in the resulting section and is displayed according to the active sort. **Add Tab** inserts immediately after the focused tab, or appends when no tab has focus.
- Dragging an existing link into another section moves it to the destination section and retains the tab's active sort. Dragging a link to a new position within the same section switches the sort to **Custom** and uses the resulting visible order as the new manual order.
- Every link belongs to a section. When a link is added or moved into a tab with no sections, create a default section and place the link in it.
- **Move to Tab** lets the user choose another tab and a section within it. Choosing a section appends the link to that section before applying the destination tab's active sort. Choosing the tab name directly appends the link to the last section, creating the default section if needed.
- Let users rename a link or tab inline with a slow double-click. The first click selects the item, and a second deliberate click on its name starts editing.

### Folder drag-and-drop

- When a folder is dropped, add links for its immediate files to the current tab. Skip subfolders and their contents.
- If the current tab is empty and still has its automatic name (for example, **Tab 1**), rename it to the source folder's name. Retain the name of a custom-named or populated tab.

### Sorting and section boundaries

- Provide **Name**, **Type**, and **Custom** sort options. Adding links, including by drag-and-drop, preserves the active sort. Switching to **Name** or **Type** preserves the manual order for later use.
- Apply **Name** and **Type** sorting independently within each section of the link list. Section headers stay in place, and each link stays in its section.
- **Sort by Type** orders links by target type, then by link name within each type.
- Allow users to drag a section header to move the section boundary. Apply the active sort within the resulting sections.

### Selection and deletion

- Confirm before deleting a tab that contains links. Canceling keeps the tab and its contents. Deleting the last tab restores the default session layout with one empty tab using the default name. Treat deletion and creation of the replacement tab as a single undoable action.
- In the tab's right-click menu, offer **Delete All Sections and Links**. After confirmation, clear the clicked tab's contents and keep the tab. Canceling preserves the contents. Treat clearing the tab as one undoable action.
- Allow selection of one or more links or one or more section headers. Changing the selection to the other kind clears the previous selection.
- If **Delete Section and Merge** would leave retained links without a section, place those links in a default section.
- In the section context menu, offer **Delete Section and Merge** and **Delete Section and Links**. Apply the chosen action to all selected sections after confirmation. Each section contains the links after its header up to the next header or the end of the tab. **Delete Section and Merge** removes the headers, keeps the links, and reapplies the active sort. **Delete Section and Links** removes the headers and the links that belonged to those sections before deletion. Canceling leaves the selection intact. Each confirmed operation counts as one undoable action.

## Undo

- Before carrying out a non-undoable action, warn the user that it cannot be undone. Proceed only if the user confirms, and leave the action unperformed if they cancel.
- Record every successful, reversible session edit in an undo history, including tab edits, link edits, and manual reordering. Each **Undo** (`Ctrl+Z`) reverses the most recent edit that has yet to be undone in the current session. Users can invoke Undo repeatedly to reverse multiple edits in reverse order until the history is exhausted. Treat a multi-link move, deletion, or folder drop as one action. Canceled or failed edits do not enter the history.
- Keep the undo history after **Save**. Undoing a saved link rename restores its previous name in the current session. The restored name is a pending edit and requires a confirmed save to write it to the session file.
- Capture a temporary session snapshot when a session is opened or created. **Undo All** restores the session to that snapshot after confirmation, including when changes have been saved since opening. Clear the undo history after restoring the snapshot. The restored state requires a confirmed save to write it to the session file.
## Menu actions and shortcuts

Place **File**, **Edit**, and **Help** in the menu bar at the top of the main window. The **Edit** menu is accessible from either pane. Show only actions that apply to the current tab, selection, and available destinations.

Display each shortcut next to its menu action. Link-list shortcuts apply when the link list has focus so they do not intercept text entry.

| Action | Menu location | Shortcut | Behavior |
| --- | --- | --- | --- |
| New | File | `Ctrl+N` | Create a blank session and prompt for its save location. Warn the user and require confirmation before overwriting the current session file. If the user chooses a different location, update the INI file to use the new path at startup after the new session is saved successfully. Canceling creation keeps the current session and default path. |
| Open | File | `Ctrl+O` | Choose an existing session file, validate it, and apply the legacy conversion flow if needed. Remember the path of the successfully opened session as the startup default. |
| Save | File | `Ctrl+S` | Follow the confirmation flow under **Saving and pending edits**. |
| Undo All | Edit | `Ctrl+R` | Restore the opening snapshot as described under **Undo**. |
| Exit | File | `Alt+F4` | Close the application after resolving any pending edits. |
| Select All | Edit and link-list context menu | `Ctrl+A` | With a link selected, select all links in its section. A second consecutive invocation replaces the link selection with all section headers in the current tab. With a section header selected, select all section headers in the current tab. |
| Add Section | Edit and link-list context menu | `S` | Add a section to the current tab. |
| Run Selected Links | Edit and link-list context menu | `R` | Follow the **Batch launch** rules for selected links. |
| Delete Selected Links | Edit and link-list context menu | `Delete` | Confirm before removing one or more selected links. Canceling preserves the links. |

- Provide **Run** and **Delete** buttons for selected links in the current tab. **Run** launches the selection, and **Delete** opens the link deletion confirmation prompt. Use the section context menu for section deletion.

## Settings, notifications, and logging

- Use the version-independent filename `link-manager.ini` for program settings. Legacy INI migration is outside the scope.
- Bundle an INI file with default settings. Let users edit those settings through the application UI and save their changes to the INI file.
- In the notification pane, show current operations and brief results regardless of the configured log level. Examples include “Running Link 1” and “Session file saved successfully.” Keep this history in memory for the current run.
- Write detailed diagnostics to the log file when a log level is configured. Only write messages permitted by that level.

## Help menu

- **About** displays the program author, version, and runtime requirements.
- **Instructions** displays program instructions or opens `README.md` or an equivalent user guide.

## Portability and platform coverage

- Keep the portable app, its settings, default session, and any log files within the program directory. A custom session may live elsewhere.
- Target portable Windows 7 and later releases for both 32-bit and 64-bit systems where feasible. Verify each architecture claimed in the release.
- Keep macOS and Linux as stretch goals.
