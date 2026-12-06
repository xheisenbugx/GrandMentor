# Android parity with docs/FEATURES.md

Each row of FEATURES.md §2 ("Mapping to GrandMentor"), the Android screen that implements it, the PR,
and what has **not** been verified. Everything else was checked on the Pixel 8 (phone) and Pixel
Tablet emulators, Android 16. **Nothing has been run on a real device yet**, so that applies to every
row and is not repeated below.

Paths are under `android/app/src/main/java/io/github/xheisenbugx/grandmentor/`.
PRs: [#28](https://github.com/xheisenbugx/GrandMentor/pull/28) scaffold,
[#29](https://github.com/xheisenbugx/GrandMentor/pull/29)/[#30](https://github.com/xheisenbugx/GrandMentor/pull/30) foundation,
[#32](https://github.com/xheisenbugx/GrandMentor/pull/32) puzzles,
[#33](https://github.com/xheisenbugx/GrandMentor/pull/33) home/insights/profile/backup/mentor,
[#34](https://github.com/xheisenbugx/GrandMentor/pull/34) openings/repertoire/endgames,
[#35](https://github.com/xheisenbugx/GrandMentor/pull/35) list strings,
[#36](https://github.com/xheisenbugx/GrandMentor/pull/36) analysis/editor/review/library,
[#37](https://github.com/xheisenbugx/GrandMentor/pull/37) play,
[#38](https://github.com/xheisenbugx/GrandMentor/pull/38) learn,
[#39](https://github.com/xheisenbugx/GrandMentor/pull/39) backup merge fix (Rust, web too),
and [#40](https://github.com/xheisenbugx/GrandMentor/pull/40) integration (cards across features, navigation fixes, landscape layouts, jni 0.22, Baseline Profile).

| FEATURES.md item | Web route | Android | PR | Not verified |
|---|---|---|---|---|
| Home dashboard (tiles, daily puzzle, continue lesson, last game) | `#/` | `ui/home/` | #33 | — |
| Bot selection screen | `#/play` | `ui/play/PlayScreen.kt` | #37 | — |
| Play vs bot (board, chat bubble, clocks) | `#/play/:botId` | `ui/play/PlayGameScreen.kt`, `PlayGameState.kt` | #37 | timed games to a flag fall vs a bot |
| Hints (2-stage) | `#/play/:botId` | `ui/play/PlayGameState.kt` | #37 | — |
| Takebacks | `#/play/:botId` | `ui/play/PlayGameState.kt` | #37 | — |
| Assisted toggles (eval bar, threats, suggestion arrows) | `#/play/:botId` | `ui/play/PlayScreen.kt`, `LiveEngine.kt` | #37 | blindfold, premoves, typed moves in a bot game (unit tests only) |
| Auto-save finished games | `#/play/:botId` | `ui/play/PlayGameState.kt` | #37 | — |
| Game-over modal with "Game Review" | `#/play/:botId` | `ui/play/PlayGameScreen.kt` | #37 | — |
| Game Review summary (accuracy, est. rating, counts, coach summary) | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | #36 | — |
| Move-by-move review with badges, Best / Retry / Next | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt`, `ReviewSession.kt` | #36 | "Retry" on a mistake (unit tests only) |
| Key moments navigation | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | #36 | — |
| Retry mistakes | `#/review/:gameId` | `ui/analysis/ReviewSession.kt` | #36 | unit tests only |
| Review progress while analysing | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | #36 | — |
| Analysis board (engine lines, eval bar, FEN/PGN load, flip) | `#/analysis` | `ui/analysis/AnalysisScreen.kt`, `AnalysisController.kt` | #36 | — |
| Variations / move tree | `#/analysis` | `ui/analysis/MoveTree.kt`, `TreeView.kt` | #36 | — |
| Mentor chat ("Ask the coach") | `#/analysis`, `#/review` | `ui/analysis/MentorChat.kt`; optional Claude key in Settings → Mentor | #36, #33 | a real Claude call with a key (offline coach checked) |
| Position ideas ("What's the plan?") | `#/analysis` | `ui/analysis/MentorChat.kt` | #36 | — |
| Explain this move | `#/analysis`, `#/review` | `ui/analysis/ReviewSession.kt`, `ui/play/PlayGameState.kt` | #36, #37 | in Review (test games had no mistakes); checked in Play |
| Opening name display | analysis, play, review | `ui/analysis/`, `ui/play/` | #36, #37 | — |
| Rated puzzles + rating delta | `#/puzzles` | `ui/puzzles/SolverScreen.kt`, `PuzzleRunner.kt` | #32 | — |
| Puzzle themes filter | `#/puzzles` | `ui/puzzles/PuzzlesScreen.kt`, `SolverScreen.kt` | #32 | — |
| Daily puzzle | `#/puzzles/daily` | `ui/puzzles/SolverScreen.kt` | #32 | — |
| Puzzle Rush (3/5 min, Survival, 3 strikes) | `#/puzzles/rush` | `ui/puzzles/RushScreen.kt` | #32 | the timed modes and a personal-best run (Robolectric only) |
| Puzzle Battle vs bot (P2) | — | not in the web app either | — | n/a |
| Courses list by category | `#/learn` | `ui/learn/LearnScreen.kt` | #38 | — |
| Course detail (lessons + checkmarks) | `#/learn/:courseId` | `ui/learn/LearnScreen.kt` | #38 | — |
| Interactive lesson step player | `#/learn/:c/:l` | `ui/learn/LessonScreen.kt`, `LessonPlayer.kt` | #38 | — |
| Openings library (search, side, level) | `#/openings` | `ui/openings/OpeningsScreen.kt` | #34 | — |
| Opening detail: line, ideas, traps, play through, practice | `#/openings/:id` | `ui/openings/OpeningDetail.kt` | #34 | — |
| Opening explorer (book continuations) | `#/openings/:id`, `#/analysis` | `ui/openings/OpeningDetail.kt`, `ui/analysis/AnalysisScreen.kt` | #34, #36 | — |
| Opening practice (from memory) | `#/openings/:id` | `ui/openings/OpeningDetailModel.kt`; vs bot via `ui/play/` | #34, #37 | — |
| Endgame drills list | `#/endgames` | `ui/endgames/EndgamesScreen.kt` | #34 | — |
| Endgame drill vs engine | `#/endgames/:id` | `ui/endgames/EndgameDrillModel.kt` | #34 | a drill played to a win or a draw (loss checked) |
| Game library (filters, search, favourite, tags, notes) | `#/library` | `ui/library/LibraryScreen.kt` | #36 | — |
| PGN import / export | `#/library` | `ui/library/LibraryScreen.kt` (Android file picker) | #36 | — |
| Stats / insights | `#/profile`, `#/insights` | `ui/profile/`, `ui/insights/` | #33 | charts with many reviewed games (test device has few) |
| Board/piece themes, sounds, coords, dots, animation, auto-queen, notation, dark/light | `#/settings` | `ui/settings/SettingsScreen.kt` | #29, #30 | — |
| Coordinates trainer | `#/drills` | `ui/learn/DrillsScreen.kt`, `DrillGame.kt` | #38 | other drill types to the result screen |
| "Basics" star stages | `#/learn/basics/…` | `ui/learn/LessonPlayer.kt` | #38 | — |
| Local 2-player pass-and-play | `#/local` | `ui/play/LocalScreen.kt` | #37 | — |

Pages beyond FEATURES.md §2 that the web has, also ported:

| Web page | Android | PR | Not verified |
|---|---|---|---|
| Repertoire (`#/repertoire`) | `ui/repertoire/` | #34 | "Add it" / "Extend this line" from recent games (UI test only) |
| My mistakes, weekly puzzle set | `ui/puzzles/MistakesScreen.kt`, `WeeklyScreen.kt` | #32 | — |
| Classic games (`#/classics`) | `ui/learn/ClassicsScreen.kt`, `ClassicPlayer.kt` | #38 | answering a "pause and think" question, the eval bar |
| First week (`#/start`, Home card, Settings section) | `ui/learn/StartScreen.kt`, `FirstWeek.kt` | #38, #40 | the confetti on a device |
| Position editor (`#/editor`) | `ui/analysis/EditorScreen.kt` | #36 | — |
| Backup / restore (Settings → Your data) | `ui/settings/` | #33, #39 | — (export + merge restore checked on the tablet; #39 fixes a merge bug) |

Cross-feature checks (#40): every page reachable from the sidebar / bottom bar / More;
in-page links and Back; bot game → review → library; review mistake → My mistakes → solved; lesson
with board moves; backup export → merge restore; Spanish and back; light/dark; rotation on game and
lesson screens; process death on review, lesson, a deep Library → Review → Analysis stack and a game
in progress. No crashes or ANRs in logcat.

Not applicable on Android: phone pairing and LAN sync (the app runs no server for another device to
reach; backup/restore moves data instead), keyboard shortcuts without a hardware keyboard (with one,
the classic player and drills support them), hover previews (press-and-hold instead), URL sync.
