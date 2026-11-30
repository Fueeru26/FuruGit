# Changelog

All notable changes to FuruGit are listed here. The version number is only raised when the maintainer decides to release.

## Code structure guide (for maintainers and future sessions)

This section is a standing note, not part of any version. Follow it when revising the code in any session.

**Rule: keep to this layout.** The big files (`GitEngine.kt`, `Actions.kt`, `SettingsPages.kt`, `Glass.kt`, `Ui.kt`) were already split into it, so put new code in the matching folder, one responsibility per file, and package name = folder path. Split a file again once it grows large. `ui/manage/` (the Manage tab menu list), `ui/filemanager/`, `ui/repobrowser/`, `github/contents/`, `ui/releases/`, `ui/workflows/`, `ui/artifacts/`, `ui/reflog/`, `ui/notifications/`, `ui/compare/`, `ui/blame/`, `ui/stats/`, `git/reflog/`, `github/stats/`, `ui/secrets/`, `github/secrets/`, `ui/stash/`, `ui/pullrequests/`, `ui/issues/`, `ui/ignore/`, `git/ignore/`, `github/pullrequests/` and `github/issues/` are additions to the layout below (add a folder like these for every new Manage menu), and `App.kt`, `CrashActivity.kt` and `CrashHandler.kt` stay in the root package.

Target layout of `com.furugit.app`:

```
com.furugit.app/
│
├── core/
│   ├── security/
│   ├── storage/
│   ├── network/
│   └── common/
│
├── git/
│   ├── repository/
│   ├── status/
│   ├── commit/
│   ├── branch/
│   ├── stash/
│   ├── remote/
│   ├── diff/
│   └── history/
│
├── github/
│   ├── auth/
│   ├── actions/
│   ├── artifacts/
│   ├── workflows/
│   └── releases/
│
├── data/
│   ├── database/
│   ├── preferences/
│   └── backup/
│
├── ui/
│   ├── repository/
│   ├── changes/
│   ├── branch/
│   ├── sync/
│   ├── history/
│   ├── actions/
│   ├── settings/
│   └── components/
│
└── MainActivity.kt
```

Old layout (before 1.02): only `data/`, `git/` and `ui/`. `GitEngine` became one object per area (`GitRepository`, `GitStatus`, `GitCommit`, `GitDiff`, `GitBranch`, `GitMerge`, `GitStash`, `GitRemote`, `GitSync`, `GitHistory`, `GitProgress`) and `ActionsApi` was split into `ActionsApi`, `GhRest`, `ArtifactsApi` and `WorkflowScanner`.

## 1.02

### Changed
- The bottom navigation now has **4 tabs** instead of 5: **Repositories** (no longer shortened to "Repo"), **Changes**, **Manage** and **Actions**.
- The new **Manage** tab is a list of menus (title and description, same style as FuruArc's menu list). **Branch** and **Synchronization** (was "Sync") moved here and open as their own pages with a back button; their content is unchanged. More menus can be added to this list later.
- **Repositories tab**: tapping the active repo now checks it first: a folder without `.git` opens the Init window; a repo with `.git` but no remote opens Synchronization so you can add one; otherwise it opens the Changes tab as before.
- **Stash** page now has a summary card (branch, changes ready to stash, saved stashes), *Stash changes*, *Quick stash*, *Pop latest*, *Delete all*, an empty-state card and tips; more space between the repo name and the buttons (also on Branch, Synchronization, PR Manager, Issues and Ignore & Attributes).
- **Download** with no Output Folder set now opens a red message window with *Close* and *Settings*; *Settings* opens App Settings scrolled to Download Settings.
- **Debug builds can update each other**: `app/debug.keystore` (the standard Android debug key, not a release key) is now committed and used to sign every debug build, so a new debug APK installs over the old one. Builds signed with the old random runner keys must be uninstalled once; after that updates work. (`.gitignore` no longer ignores this one file.)
- **Keyboard**: in every text field, pressing back or tapping outside the field closes the keyboard and returns the field to its normal (unfocused) look, including fields inside dialogs.
- **Manage menu order**: File Manager, Synchronization, Branch, Stash, PR Manager, Commit History, Issues, Ignore & Attributes.
- **Repo Stats** (new, top of Manage): GitHub overview (stars, forks, watchers, open issues, license, dates, size, topics), a languages bar with percentages, top contributors, a 26-week commit chart, 14-day traffic (needs push access), and local numbers (commits, branches, tags, stashes, `.git` size, file count).
- **Compare** (new menu): pick a Base and a Compare ref (branch, tag, commit), see the changed files with +/- counts, the commit list, and each file's colored diff; *Create a PR from this* opens the PR form with the branch names and commit messages pre-filled. **Blame**: every line with the commit and author that last changed it (colored by commit, 50 lines per page, tap for the commit); open it from the File Manager (More) or the text viewer for a file of the active repository.
- **PR review** in PR Manager: changed files with their diffs, earlier reviews, and Approve / Request changes / Comment. **Labels, assignees and milestone** (including creating a milestone) for both Issues and PRs.
- File Manager: **favorites and recent** (star icon: add the current folder, jump to a favorite or recent item), **bulk rename** (find and replace, prefix, suffix, numbering with {n} / {name} / {ext}, lower / upper case, with a preview and collision checks), and a **storage analyzer** (button next to Trash: folder contents by size with percentages, or the 50 largest files; move items to the Trash or show them in the File Manager).
- **Pull to refresh on every page**: pull a page down to drag a white refresh icon; release to reload the page, and the icon spins until loading finishes and then disappears. It is turned off while editing text so edits are not lost.
- Archive browsing now also reads **RAR** files (read-only: copy, extract and preview; Cut and Delete need a ZIP). The selection menu item "Extract to the ZIP folder" became **Extract to…**, which opens the storage folder picker to choose the destination.
- Fixed missing spacing between the Artifacts / Cache buttons and the summary card in the Artifact & Cache Manager.
- **Notifications**: a bell icon left of the settings gear opens a glass pop-up (same style as the selection menu) listing what needs attention for the active repository: uncommitted changes, unfinished merge, commits to push or pull, stashes, open PRs and issues, a failed or running Actions run, and FuruGit updates. A red dot shows when something new appears. The GitHub items are fetched in the background and skipped silently when offline.
- **Amend, Undo commit and Squash** on the Commit History page (amend the last commit message and staged changes; undo the last commit keeping changes staged or unstaged; squash the latest N commits into one). They rewrite local history, so a normal Push is rejected if the commits were already pushed (FuruGit never force-pushes). New **Reflog & Recovery** menu: lists where HEAD or a branch pointed, to create a branch from a lost commit, reset to it (soft / mixed / HARD) or cherry-pick it.
- **Artifact & Cache Manager** (in Manage under Workflow Manager): list artifacts with size and run, download to the Output Folder, delete, delete all expired ones; list caches with the repository usage, delete one or all.
- **Trash** in the File Manager (button below the list card): deleting now moves items to a hidden `.FuruGitTrash` folder on the main storage (instant, no copy); the Trash page restores one, selected or all items, deletes them permanently, empties itself and auto-deletes items older than 30 days, with the same list design and 50-per-page pagination. "Delete forever (skip the trash)" is in More. 
- **ZIP browsing without extracting**: tapping a ZIP opens it as a folder; preview entries, select them, then Copy or Cut (onto the File Manager clipboard, then Paste in any folder; Cut also removes them from the ZIP), extract the selection, extract all, or delete entries from the ZIP.
- **New compact list design** for the File Manager and the Repo Browser: shorter rows (40dp icon box, name, then one line with the item count or file size on the left and the date and time on the right) with a selection checkbox at the end of every row. Under the top pagination, a larger "N items" text (or "N selected") sits on the same row as two icons: a selection menu (Copy, Cut, Delete, Unselect, More; Download, Delete (commit), Copy links, Unselect in the Repo Browser) that opens as a glass pop-up under the icon, and a select-all icon. The old selection bar was removed. The list, header and pagination stay together on one card.
- **Release Manager**, **Workflow Manager** and **Secrets & Variables** (new, in Manage between File Manager and Synchronization). *Release Manager*: list releases, create (tag, source branch, title, notes, pre-release, draft, auto-generated notes), edit, publish a draft, delete, view details, and manage assets (download to the Output Folder, upload from storage, delete). *Workflow Manager*: lists the workflows on GitHub; run one on any branch with its `workflow_dispatch` inputs (read from the YAML), enable / disable, run history that opens the run log, view or edit the YAML as a commit. *Secrets & Variables*: repository Actions secrets (create or replace; values are sealed-box encrypted on the phone with libsodium and can never be read back, delete) and variables (create, view, edit, delete). Tokens need *Contents*, *Actions*, and *Secrets* / *Variables* read and write respectively (classic token: `repo` + `workflow`). New dependencies: `lazysodium-android` and `jna`.
- Repositories tab and the repository list now use the GitHub icon; the File Manager selection bar has a gap above it.
- **Repo Browser** (new, top of Manage): browses the repository on GitHub, not the copy on the phone, on any branch or tag. Icon bar (up, branch / tag, open on GitHub, sort, search) with the same exclusive sort and search panels as the File Manager; search also in subfolders through the Git tree. Tap a file to preview it (text with the 50-line viewer and word search, image, audio, video); long-press for details (with the latest commit), commit history, edit and commit, delete (commit), download to the Output Folder, open / copy / share the link. *New file* and *Download repo ZIP* sit under the icons. Only GitHub-supported operations exist: no copy, cut or paste. Editing, deleting and creating files make one commit on the chosen branch (tags are read-only). Needs a GitHub token with *Contents* read and write.
- In Indonesian the File Manager menu is now called **Pengelola File**; the gap between the icon bar and the open sort / search panel was added.
- **File Manager** (top of Manage): the Up / Storage / Active repo buttons became an icon bar (up, storage, GitHub repo, sort, search); the sort and search icons show or hide their panel under the icons (above New and Paste); only one panel is open at a time. Media controls now use a play / pause icon between -10 and +10, and the text preview has spacing between its card and the buttons. The sort panel has the sort-by dropdown, an up/down arrows button (the arrow of the current order is highlighted) and "Show dotfiles"; the search panel has the search field with a search icon at its right end and "Include subfolders". The folder list, text preview and image preview now sit on a card background. Audio and video previews were rebuilt (async MediaPlayer like FuruArc; video drawn on a TextureView) and no longer rebuild themselves while playing.
- **File Manager** (top of Manage): browse storage; copy, cut, paste (keep both, overwrite or skip on conflicts), delete (extra warning for the active repository or `.git`), rename; sort by name, size, date or type; details (size, contents, modified date, access, SHA-256); search in the folder or subfolders; new folder or text file; compress and extract ZIP; share and open with other apps; multi-select with long press; back goes up one folder. Text files open in a preview and editor with 50 lines per page, line numbers, a word search with "<" and ">" buttons (whole file), go to line, copy page, and per-page editing that writes the whole file back (keeps CRLF and the final newline; up to 5 MB to edit, 10 MB to preview). Images open with pinch and double-tap zoom, audio and video with play, pause, seek and ±10 s.
- New **Permission Settings** section in App Settings (between Download Settings and Data Settings) with buttons *All files access* and *Install apps permission* that open the Android permission pages.
- Fixed: the *Install APK* window no longer closes when you open the install permission page; come back and tap it again.
- **Manage** now lists sixteen menus, each opening its own page: **Repo Browser**, **File Manager**, **Release Manager**, **Workflow Manager**, **Artifact & Cache Manager**, **Secrets & Variables**, **Synchronization**, **Branch**, **Stash** (split out of Branch), **PR Manager**, **Commit History** (moved here from the Actions tab), **Issues** and **Ignore & Attributes**.
- **PR Manager**: list pull requests by status, create one (head and base branch), view details with comments, merge (merge commit, squash or rebase), close / reopen, comment, open on GitHub. **Issues**: list by status, create, view details with comments, comment, close / reopen, open on GitHub. Both need a GitHub token with *Pull requests* / *Issues* read and write.
- **Ignore & Attributes**: edit `.gitignore` and `.gitattributes`, add one pattern or a template (Android / Gradle, Node.js, Python; line endings, binary files), and untrack files that are already tracked but match the ignore rules.
- Red dot on Manage menus: Branch (merge or conflicts unfinished), Stash (stashes exist), Synchronization (commits to push or pull), PR Manager (open PRs), Issues (open issues), Ignore & Attributes (no `.gitignore`). The PR and issue checks run in the background and are skipped silently without internet or a GitHub account.
- Source files reorganized into the package layout described in the Code structure guide above (no behaviour change).
- Guide, README and FAQ now point to *Manage › Branch* and *Manage › Synchronization*.

## 1.01

### Added
- **Git with buttons**: run Git operations without typing commands, using JGit on the device (no server in between).
  - **Repo tab**: Clone, Init, open an existing repository folder, choose the active repository. Folders are opened by real path (not copied) with the "All files access" permission.
  - **Changes tab**: status, Stage selected / Stage all, Unstage, Discard selected changes, coloured diff, Commit, **Commit & Push**, conflict resolution (Mine / Theirs / manual Edit), Abort merge.
  - **Branch tab**: local and remote branches, create, switch, merge, delete; Stash (save, apply, pop, drop, delete all).
  - **Sync tab**: Fetch, Pull (merge or rebase), safe Push (always fetches first, never forces), manage remotes.
  - **Actions tab** (was History): GitHub Actions runs (live from GitHub, so deleted runs / workflows disappear), re-run, open, delete a run, and a **Run Actions** page that scans `.github/workflows` and re-runs ticked jobs without a new commit. The commit history (log, Cherry-pick, Revert, Reset, Tags) moved to a *Commit history* button in this tab.
- **Confirmation window** before every button that runs an action (stage, commit, commit & push, fetch, pull, push, switch branch, stash apply / pop, reset, push / delete tag, resolve conflict, init, save identity, GitHub login, and so on).
- **Settings** (gear icon in the top bar), shown as a grid of tiles (3 per row, icon and label only):
  - **GitHub Settings**: storage permission, Git identity, accounts and authentication (Personal Access Token and OAuth Device Flow; tokens are stored encrypted).
  - **App Settings**: theme mode (Follow System / Light / Dark) and language (Follow System / English / Indonesian; a system language other than Indonesian uses English).
  - **Activity Log**: record of the operations that were run, with Copy and Clear.
  - **Guide**: what Git is, the Git commands and their buttons, how the app works, resolving conflicts and troubleshooting.
  - **Check for Updates**: same mechanism as FuruArc. The app checks the releases of `Fueeru26/FuruGit` silently when it opens (at most every 6 hours); when a newer version exists, an update window appears right away (once per version) with the release notes and a **Download latest version** button. The APK downloads in its own window (progress bar, *Cancel download*, *Close*; progress also in the notification when notifications are enabled), then **Install app** opens the system installer. A red dot on the gear icon and on the *Check for Updates* tile shows that a new version is available. Tapping the tile opens the same window with the result of a fresh check.
  - **About**: developer, contact, donation, problem report by email and "About the App".
- **Design** identical to FuruArc's Blue Blossom look: blossom background image, glass cards with a light rim, blue glow and corner flowers, gradient buttons and icon badges, field-style inputs and dropdowns, the floating glass navigation bar, section titles with lines, the Qanelas font, and FuruArc's animations (springy press, staggered card entrance, scroll jelly, sliding tab / rising page / sinking back transitions). There is no theme color option; only theme mode and language.
- Status markers ("● Active", the active branch and remote) are capitalised and coloured: white / black while loading, green when connected, red when the connection fails (the active repo then reads "● Failed").
- Dialog buttons are now one row of equal columns instead of stacked lines; the result window has a centred **Close** button, no longer closes by itself, and its check / cross animates more slowly.
- The loading bar sits centred between the tab title and the content.
- **Actions tab**: new run menu entries **Download Artifacts** (tick the artifacts, then Download with a progress window and *Run in Background*) and **View / Download Logs** (a log page where each job is a collapsible card showing the whole log, 50 lines per page with FuruArc-style page navigation and *Go to page*, or download per-job `.log` files). Runs in progress show a spinning yellow dot, the list refreshes by itself every 8 seconds while something is running, and a toast tells when a run finishes. **Bulk delete runs** (failed, older than 7 / 30 days, all finished). **Run Actions** now reads `workflow_dispatch` inputs (checkbox, dropdown, text) and can start a new run with them.
- **App Settings › Data Settings**: **Export App Data** / **Import App Data**. One password-protected file (AES-256-GCM, key from PBKDF2) holds the settings, repository list and active repo, output folder and the GitHub accounts (tokens), so after uninstalling and reinstalling a debug build you only import it. The file is saved / opened with the system file picker, so it survives uninstalling the app.
- **Loading once**: the five tabs are created once and kept, so switching tabs no longer reloads. Tabs load when the app opens (in the background), and again only after something changes (a Git operation, a repo added / removed / switched, returning from Settings), when the internet comes back after a drop, when file access is granted, or when you tap the active tab again. Switching back to a loaded tab keeps its scroll position and replays the card entrance animation.
- **Actions tab, more**: **Cancel run** for runs in progress (the run menu now only offers what applies: running runs get Cancel, finished runs get Re-run / Delete). The log page has a **search** across all jobs with next / previous match (jumps to the right job and page and highlights the line), a **First error** button, coloured lines (errors red, warnings yellow, step titles bold, ANSI codes removed), and **Copy page** / **Share log** per job. When *Enable Notifications* is on, a notification tells when a run you started or watched finishes, even after leaving the Actions tab (checked every 15 seconds while a run is active; it stops if Android kills the app process).
- **App Settings › Download Settings**: output folder and *Enable Notifications* (progress and result in the notification shade). Download buttons need the output folder first.
- The navigation bar hides while the keyboard is open. The active repo reads "● Processing" while its status loads. The check / cross of the result window draws faster while the circle keeps its speed.
- **Result window**: after confirming an action, a window shows an animated green check (success) or red cross (failure) with a message below it.
- A new app icon.
- **Crash screen**: an unhandled crash is saved and shown on screen (separate `:crash` process) so the error message can be copied and reported.
- Repository files: README (English and Indonesian), LICENSE (GPL-3.0), SECURITY, CONTRIBUTING, CODE OF CONDUCT, THIRD_PARTY_NOTICES, docs (FAQ, Privacy), issue and pull request templates, GitHub Actions workflows (build, release).

### Fixed
- The active repository marker is now a large green dot with "Active" at the right end of its card.
- More space between the Fetch / Pull / Push buttons and the "Pull with rebase" checkbox, and between the Branch / Tags buttons and the History list.
- Buttons whose label needs two lines (for example "Open folder", "Commit & Push", "Stash changes") no longer shift down or get clipped: every button is exactly 44 dp high, uses one line and shrinks long text, so buttons side by side line up exactly.
- The toolbar title now changes immediately when switching between tabs (it used to show the previously selected tab).

### Added (more)
- **Actions tab**: **Auto-extract Artifacts** (each downloaded artifact `.zip` is extracted into a folder named after the artifact) and **Install APK** straight from a downloaded artifact (extracted folder or the original `.zip`; if there are several APKs you pick one).
- **Last message** button in the Changes tab: fills the commit message (and description) from the latest commit.
- Tapping the **active repository** card in the Repo tab opens the Changes tab.

### Changed
- Spacing now follows FuruArc: 16 dp between cards, 16 dp card padding, 12 dp before buttons and fields, roomier line spacing, and section titles in the accent color.
- App Settings now uses FuruArc-style dropdowns (Theme Mode, Language) and the scrolling named color circles; the extra description lines were removed.
- About: contact links have icons, donation shows only the platform names as links followed by the support note (same layout as FuruArc).

## 1.00

First release.
