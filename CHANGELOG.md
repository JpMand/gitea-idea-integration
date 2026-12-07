<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Gitea PR & Code Review Changelog

## [Unreleased]

### Added

- Create pull requests from the IDE: Git ▸ Create Gitea Pull Request…, the branches popup, or the "+" of the Pull
  Requests tool window. Pick the base branch, edit the title and description (prefilled from the commits and the
  repository's PR template), mark it as work in progress, request reviewers and add labels, with a preview of the
  commits and changed files. A branch that isn't pushed yet is pushed on create, and an already open pull request
  for the same branches is linked instead.

### Fixed

- Fix an IDE error ("Attempt to take write-intent lock") when opening the Submit Review popup, and the same error
  when Git asks for Gitea credentials or the pull request branch checkout asks to fix its upstream.
- Fix an IDE error ("illegal component position") when opening Timeline if two of its
  events looked the same, such as a review requested from two teams at once.

## [1.2.0]  - 2026-11-10

Now supports 2026.3 IDEs.

>  2026.2 support will remain in 1.1.x versions, while 1.2.x will support only 2026.3 and forward.

### Added

- In-editor review marks the lines the pull request changes in the gutter, in the review color the
  bundled GitHub/GitLab plugins use. Clicking a marker shows the base text and opens the pull request diff at that line. (by @sever0x)

### Changed

- Increase context lines for the Review comment diff to 4, matching Gitea's
- Restart is now required when updating the plugin. 

### Fixed

- Fixed CRLF issues while reading comments diffs in in-editor review (which caused error that made the comment not appear at all).

## [1.1.1] - 2026-10-13

### Changed

- Allow reply to outdated review threads, matching Gitea's behavior.

### Fixed

- Fix missing code inspections and "Jump To Code" feature from Diff views.
- Fix actions to be `dumbAware`, avoiding no response during project analysis.

## [1.1.0] - 2026-10-07

### Added

- Read-only browsing of public repositories' pull requests without an account: Gitea servers are
  detected from the project's Git remotes, and *Log in to comment…* in the conversation adds an
  account for the server
- Setting to accept Gitea dev builds and release candidates, in Settings > Version Control > Gitea
- Errors from the plugin can be reported to JetBrains Marketplace from the IDE's error dialog

### Changed

- The tool window is now named *Gitea PR*, with new plugin and tool window icons, and pull request
  tabs in the editor get their own icon
- Login and Gitea detection require a Gitea 1.27 or later release; Forgejo isn't supported
- Open in Browser is offered only for remotes on a Gitea server
- Updated Logos & Icons

### Fixed

- With a commit selected in the Details tab, opening a file from the changes tree shows that
  commit's diff instead of the whole pull request's, including files the commit changed that
  aren't in the final diff
- Opening a review thread's file from the conversation shows the diff at the commit the review was
  made on and scrolls to the thread's line, outdated threads included

## [1.0.0-alpha] - 2026-10-05

First public pre-release.

### Added

- Pull Requests tool window for the project's Gitea remote, with state, author and label filters
- Pull request details: description, participants, labels, status checks, commits and changed
  files
- Conversation timeline with replies, edits, resolve/unresolve and deletion of comments
- Code review in the diff viewer or directly in the editor: draft comments, suggested changes
  applied in one click, and approve / request changes / comment verdicts
- Merge with a choice of method, close/reopen, branch checkout and reviewer requests
- @-mention completion in comment editors
- Token login with multiple accounts and servers, including servers on a sub-path or plain HTTP
- Git HTTPS authentication with the account's token
- Gitea tab in *Get from Version Control* for cloning
- Open in browser and copy link for files, lines and commits
- Requires Gitea 1.27 or later and IntelliJ IDEA 2026.2

[Unreleased]: https://github.com/JpMand/gitea-idea-integration/compare/1.2.0...HEAD
[1.2.0]: https://github.com/JpMand/gitea-idea-integration/compare/1.1.1...1.2.0
[1.1.1]: https://github.com/JpMand/gitea-idea-integration/compare/1.1.0...1.1.1
[1.1.0]: https://github.com/JpMand/gitea-idea-integration/compare/1.0.0-alpha...1.1.0
[1.0.0-alpha]: https://github.com/JpMand/gitea-idea-integration/commits/1.0.0-alpha
