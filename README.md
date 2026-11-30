<p align="center">
  <img src="docs/pictures/icon.png" alt="FuruGit" width="128">
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue.svg"></a>
  <img alt="Platform: Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-1.9.22-7F52FF.svg">
  <img alt="JGit" src="https://img.shields.io/badge/JGit-5.13-F05032.svg">
  <a href="https://github.com/Fueeru26/FuruGit/releases"><img alt="Release" src="https://img.shields.io/github/v/release/Fueeru26/FuruGit?include_prereleases"></a>
  <a href="https://github.com/Fueeru26/FuruGit/actions/workflows/build.yml"><img alt="Build" src="https://github.com/Fueeru26/FuruGit/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/Fueeru26/FuruGit/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/Fueeru26/FuruGit/total"></a>
</p>

# FuruGit

**English** | [Bahasa Indonesia](README_ID.md)

**FuruGit** is an Android Git client that runs Git commands with **buttons instead of typed commands**. Clone, stage, commit, branch, merge, stash, pull, push, browse history and resolve conflicts, all on your phone, directly on the repositories in your storage. It uses [JGit](https://www.eclipse.org/jgit/), so everything runs on the device with no server in between.

The interface is available in **Indonesian and English** (it follows the system language by default), with light and dark themes in the same Blue Blossom look as FuruArc.

> **Note**
> FuruGit changes files in your repositories. Every button that runs an action asks for confirmation first, but actions such as *Discard changes* and *Reset HARD* cannot be undone.

## Contents

- [Features](#features)
- [Settings](#settings)
- [Signing in to GitHub](#signing-in-to-github)
- [Installation](#installation)
- [Building from source](#building-from-source)
- [Project structure](#project-structure)
- [Documentation](#documentation)
- [Contributing](#contributing)
- [License](#license)
- [Credits](#credits)

## Features

| Tab | What it does |
| --- | --- |
| **Repositories** | Clone from GitHub, Init a new repository, open an existing repository folder (by real path, for example `/storage/emulated/0/FuruArc/Github/FuruArc`), choose the active repository. |
| **Changes** | Status, Stage selected / Stage all, Unstage, Discard selected changes, coloured diff, Commit (with a **Last message** button), **Commit & Push** (stage, commit, check the remote, push), conflict resolution (Mine / Theirs / manual Edit), Abort merge. |
| **Manage** | A list of menus (title and description) that open their own page. A red dot marks a menu that needs attention. **Repo Stats** (stars, forks, languages bar, top contributors, 26-week commit chart, 14-day traffic, plus local commit / branch / tag counts and `.git` size), **Repo Browser** (browse the repository on GitHub by branch or tag; sort, search also in subfolders, details, commit history, text / image / audio / video preview, edit and delete files and create new files as commits, download a file or the repo ZIP, open / copy / share links; no copy, cut or paste because GitHub has none; needs a token with *Contents* read and write), **File Manager** (an icon bar: up, storage, active repo, sort, search; the sort and search panels open under the icons; copy, cut, paste, delete, rename; details with SHA-256; new folder or text file; compress and extract ZIP; share; text preview and editor, 50 lines per page with word search and "<" ">" buttons; image, audio and video preview; ZIP and RAR files open as a folder you can browse, preview, copy or extract from without extracting everything (Cut and Delete need a ZIP); favorites and recent items (star icon), bulk rename, a storage analyzer (largest folders and files), **Blame** for files of the active repository, and deleted items go to a **Trash** (button at the bottom) that restores them and empties itself after 30 days; needs *All files access*), **Release Manager** (list, create, edit, publish drafts and delete GitHub releases; download, upload and delete assets), **Workflow Manager** (workflows on GitHub: run with `workflow_dispatch` inputs on any branch, enable / disable, run history, view or edit the YAML as a commit), **Artifact & Cache Manager** (GitHub Actions artifacts: download, delete, delete the expired ones; caches: usage, delete one or all), **Secrets & Variables** (repository Actions secrets, encrypted on the phone before sending and never readable again, and variables), **Synchronization** (Fetch, Pull with merge or rebase, safe Push that always fetches first and never forces, manage remotes; dot when commits are waiting to be pushed or pulled), **Branch** (local and remote branches; create, switch, merge, delete; dot while a merge is unfinished), **Stash** (summary, stash and quick stash, apply, pop, drop, delete all; dot while stashes exist), **PR Manager** (list, create, merge, close / reopen and comment on pull requests; **review** with the changed files, their diffs and Approve / Request changes / Comment; set labels, assignees and a milestone; dot when open PRs exist), **Commit History** (log, Cherry-pick, Revert, Reset soft / mixed / HARD, Tags, copy a hash; **Amend**, **Undo commit** and **Squash** the latest commits), **Compare** (diff two branches, tags or commits since they diverged, with the commit list and each file's diff, then create a PR from the result), **Reflog & Recovery** (history of where HEAD or a branch pointed: create a branch from a lost commit, reset to it, cherry-pick), **Issues** (list, create, comment, close / reopen; labels, assignees and milestone; dot when open issues exist) and **Ignore & Attributes** (edit `.gitignore` / `.gitattributes`, add patterns or templates, untrack files that are tracked but ignored; dot when there is no `.gitignore`). PR Manager and Issues need a GitHub token with *Pull requests* / *Issues* read and write. |
| **Actions** | GitHub Actions runs of the active repo (filter by branch / tag), re-run, open and delete runs (also in bulk), download artifacts and logs, view logs, install an APK from an artifact, and **Run Actions** to scan `.github/workflows` and re-run ticked jobs (e.g. debug-apk, unit-tests) without a new commit. |

### Manage runs

The **Actions** tab is a small GitHub Actions console. It reads the runs of the active repository live from GitHub, so a run or workflow you delete on GitHub also disappears from the list. Everything below works on your phone, without a new commit or push.

- **Run workflows**: the *Run Actions* page scans `.github/workflows`, lists every workflow and job with a checkbox, and re-runs the ticked jobs from the latest run. If the workflow has `workflow_dispatch`, you can also start a brand new run and fill in its inputs (checkbox, dropdown or text field) on the branch that is currently active.
- **Re-run**: re-run a whole finished run, or only one job of it.
- **Cancel a run**: stop a run that is queued or in progress. The run menu only offers what applies: running runs get *Cancel*, finished runs get *Re-run* and *Delete*.
- **Watch progress**: runs in progress show a "Running" badge, the list refreshes by itself every 8 seconds, and a toast tells you when a run finishes. Filter the list by **branch**, **tag** or **status** (running, success, failed, cancelled).
- **View run logs**: every job is a collapsible card showing the whole log, 50 lines per page with page navigation. Errors are red, warnings yellow and step titles bold, and the ANSI colour codes are removed. You can **search** across all jobs (next / previous match jumps to the right job and page and highlights the line), jump to the **first error**, **copy** a page, or **share** a job's log as a text file.
- **Download run logs**: save the log of each job as a `.log` file in your output folder (tick the jobs you want).
- **Download artifacts**: tick the artifacts of a run and download them with a progress window. *Run in Background* closes the window while the download continues, and a notification shows the progress and the result.
- **Auto-extract**: with *Auto-extract Artifacts* on, each artifact `.zip` is extracted into a folder named after the artifact and the `.zip` is removed.
- **Install an APK straight from an artifact**: when a downloaded artifact contains an APK, an **Install APK** button opens the system installer right away (if the artifact has several APKs you pick one). It works with the extracted folder and with the original `.zip`.
- **Delete runs**: delete one run, or **Bulk delete** failed runs, runs older than 7 or 30 days, or all finished runs. FuruGit shows how many runs match and asks for confirmation first.
- **Open on GitHub**: open the run page in the browser.
- **Notifications**: with *Enable Notifications* on, a notification tells you when a run finishes, even after you leave the Actions tab (it checks every 15 seconds while a run is active, and stops if Android kills the app).

Permission shortcuts are in **Settings > App Settings > Permission Settings** (*All files access* and *Install apps permission* open the matching Android permission page). Download settings are in **Settings > App Settings > Download Settings**: the output folder (required before the first download), *Enable Notifications* and *Auto-extract Artifacts*.

### More features

- **Commit & Push in one button**: stages, commits, checks the remote and pushes. Commit also has a **Last message** button.
- **Conflict resolution**: choose Mine, Theirs or edit by hand, or abort the merge.
- **Account per Git host**: sign in with a Personal Access Token or OAuth Device Flow (one account per host, such as github.com); tokens are stored encrypted with the Android Keystore.
- **Works on real folders**: repositories are opened by their real path (no copy), so other apps such as editors and AndroidIDE see the same files.
- **Built-in updater** (same as FuruArc): the app checks this repository's releases when it opens; a new version brings up an update window with the notes, an in-app APK download window and *Install app*. A red dot on the gear icon and on the *Check for Updates* tile marks a new version.
- **Export / Import App Data**: save settings, repository list and GitHub accounts into one password-protected file (AES-256-GCM) and restore it after reinstalling the app (*App Settings > Data Settings*).
- **Activity Log and problem reports**: every operation is logged, and you can send a problem report by email with the latest log attached.
- **Crash screen**: if the app crashes, the error is saved and shown on screen so you can copy and report it.
- **Light and dark themes, Indonesian and English**, with the Blue Blossom look: glass cards, springy press effect, staggered card entrance and screen transitions.

Git commands and their buttons:

| Command | In FuruGit |
| --- | --- |
| `git init` / `git clone` | Repositories > Init / Clone |
| `git status` / `git diff` | Changes tab, tap a file for its diff |
| `git add` / `git restore --staged` | Changes > Stage selected, Stage all / long press a staged file |
| `git commit` | Changes > Commit |
| `git add` + `commit` + `push` | Changes > Commit & Push |
| `git branch` / `git switch` / `git merge` | Manage tab › Branch |
| `git stash` | Manage tab › Stash |
| `git fetch` / `pull` / `push` / `remote` | Manage tab › Synchronization |
| `git log` / `reset` / `revert` / `cherry-pick` / `tag` | Manage tab › Commit History |
| Pull requests / issues | Manage tab › PR Manager / Issues |
| `.gitignore` / `.gitattributes` | Manage tab › Ignore & Attributes |

**Confirmation before every action.** Buttons that execute something (stage, commit, commit & push, fetch, pull, push, switch branch, stash apply / pop, reset, push or delete a tag, resolve a conflict, init, save identity, GitHub login) open a confirmation window first.

**Safe by design.** Push always fetches first and refuses when the remote is newer; there is no force push. On shared storage `core.filemode` and `core.symlinks` are turned off automatically so files do not all look modified.

## Settings

Tap the gear icon in the top bar.

- **GitHub Settings**: storage permission, Git identity (name and email for commits), accounts and authentication.
- **App Settings**: theme mode (Follow System, Light, Dark) and language (Follow System, English, Indonesian). *Follow System* uses Indonesian when the device language is Indonesian, otherwise English.
- **Activity Log**: the operations that were run; copy or clear them.
- **Guide**: what Git is, its commands, how the app works, resolving conflicts and troubleshooting.
- **Check for Updates**: shows the result of a fresh check, the release notes, downloads the APK in its own window and opens the system installer.
- **About**: developer, contact, donation, report a problem by email, and About the App.

## Signing in to GitHub

- **Personal Access Token (PAT)**: Settings > GitHub Settings > Add Personal Access Token. For a fine-grained token give the repository *Contents: Read and write* and *Metadata: Read*. The token is stored encrypted with the Android Keystore.
- **OAuth Device Flow**: create your own GitHub App or OAuth App, enable **Device Flow**, enter its *Client ID* in the app and log in with the code shown. Never put a client secret in the app.

Public repositories can be fetched and pulled without an account; pushing and private repositories need one.

## Installation

Download the latest APK from the [Releases](https://github.com/Fueeru26/FuruGit/releases) page and install it. Requires **Android 8.0 (API 26)** or newer. Every release lists the SHA-256 checksum of the APK (and attaches `SHA256SUMS.txt`) so you can verify the download. On first start, grant the **All files access** permission so FuruGit can open repository folders.

## Building from source

Requirements: JDK 17 and the Android SDK (platform 34). The Gradle wrapper is included.

```bash
git clone https://github.com/Fueeru26/FuruGit.git
cd FuruGit
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. You can also open the folder in AndroidIDE or Android Studio.

| Component | Version |
| --- | --- |
| Android Gradle Plugin | 8.2.2 |
| Gradle | 8.2 |
| Kotlin | 1.9.22 |
| Git engine | JGit 5.13.3 |
| UI | Views + Material Components 1.11 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 26 |

> **Signing**
> No keystore or password is stored in this repository. Debug builds need no signing. For a signed release, provide your own keystore through the environment variables `ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`, or through an untracked `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Without them `assembleRelease` produces an unsigned APK.

## Project structure

```
FuruGit/
├── app/
│   ├── build.gradle
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/                          Themes (one per accent color), fonts (Qanelas), icons, layouts
│       └── java/com/furugit/app/
│           ├── App.kt                    Application: language, theme mode, JGit setup
│           ├── MainActivity.kt           Single activity: tabs, page stack
│           ├── core/                     Shared helpers: common (I18n, errors, log), security, storage, network
│           ├── git/                      Git operations (JGit) split by area: repository, status, commit, branch, stash, remote, diff, history
│           ├── github/                   GitHub: auth, actions, artifacts, workflows, releases (updater)
│           ├── data/                     Preferences, backup, database
│           └── ui/                       Screens per tab plus components (Pal.kt, Glass*, Dialogs, BaseFragment)
├── docs/                                 FAQ and Privacy (English and Indonesian), pictures
├── .github/                              Issue and PR templates, workflows (build, release), Dependabot, funding
├── README_ID.md                          README in Indonesian
├── CHANGELOG.md                          Release notes
├── THIRD_PARTY_NOTICES.md
├── CONTRIBUTING.md
├── CODE_OF_CONDUCT.md
├── SECURITY.md
└── LICENSE
```

## Documentation

- [docs/FAQ.md](docs/FAQ.md): common questions and troubleshooting.
- [docs/PRIVACY.md](docs/PRIVACY.md): what is stored on your device and when the app connects to the internet.
- [CHANGELOG.md](CHANGELOG.md): release notes.

## Contributing

Bug reports and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first and follow the [Code of Conduct](CODE_OF_CONDUCT.md). For security issues see [SECURITY.md](SECURITY.md).

## License

FuruGit is licensed under the **GNU General Public License v3.0**. See [LICENSE](LICENSE). Third-party libraries keep their own licenses, see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Credits

- Created by **Fueeru** ([@Fueeru26](https://github.com/Fueeru26)).
- [JGit](https://www.eclipse.org/jgit/) (Eclipse Foundation): the Git engine.
- Design follows the author's other app, [FuruArc](https://github.com/Fueeru26/FuruArc).
