# Android parity with docs/FEATURES.md

Each row of FEATURES.md §2 ("Mapping to GrandMentor"), the Android screen that implements it, and the PR.
Paths are under `android/app/src/main/java/io/github/xheisenbugx/grandmentor/`.

| FEATURES.md item | Web route | Android | PR |
|---|---|---|---|
| Home dashboard (tiles, daily puzzle, continue lesson, last game) | `#/` | `ui/home/` | [#33](https://github.com/xheisenbugx/GrandMentor/pull/33) |
| Bot selection screen | `#/play` | `ui/play/PlayScreen.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Play vs bot (board, chat bubble, clocks) | `#/play/:botId` | `ui/play/PlayGameScreen.kt`, `PlayGameState.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Hints (2-stage) | `#/play/:botId` | `ui/play/PlayGameState.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Takebacks | `#/play/:botId` | `ui/play/PlayGameState.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Assisted toggles (eval bar, threats, suggestion arrows) | `#/play/:botId` | `ui/play/PlayScreen.kt` (help options), `LiveEngine.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Auto-save finished games | `#/play/:botId` | `ui/play/PlayGameState.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Game-over modal with "Game Review" | `#/play/:botId` | `ui/play/PlayGameScreen.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Game Review summary (accuracy, est. rating, counts, coach summary) | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Move-by-move review with badges, Best / Retry / Next | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt`, `ReviewSession.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Key moments navigation | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Retry mistakes | `#/review/:gameId` | `ui/analysis/ReviewSession.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Review progress while analysing | `#/review/:gameId` | `ui/analysis/ReviewScreen.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Analysis board (engine lines, eval bar, FEN/PGN load, flip) | `#/analysis` | `ui/analysis/AnalysisScreen.kt`, `AnalysisController.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Variations / move tree | `#/analysis` | `ui/analysis/MoveTree.kt`, `TreeView.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Mentor chat ("Ask the coach") | `#/analysis`, `#/review` | `ui/analysis/MentorChat.kt`; optional Claude key in Settings → Mentor (#33) | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36), [#33](https://github.com/xheisenbugx/GrandMentor/pull/33) |
| Position ideas ("What's the plan?") | `#/analysis` | `ui/analysis/MentorChat.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Explain this move | `#/analysis`, `#/review` | `ui/analysis/ReviewSession.kt`, `ui/play/PlayGameState.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36), [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Opening name display | analysis, play, review | `ui/analysis/`, `ui/play/` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36), [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Rated puzzles + rating delta | `#/puzzles` | `ui/puzzles/SolverScreen.kt`, `PuzzleRunner.kt` | [#32](https://github.com/xheisenbugx/GrandMentor/pull/32) |
| Puzzle themes filter | `#/puzzles` | `ui/puzzles/PuzzlesScreen.kt`, `SolverScreen.kt` | [#32](https://github.com/xheisenbugx/GrandMentor/pull/32) |
| Daily puzzle | `#/puzzles/daily` | `ui/puzzles/SolverScreen.kt` | [#32](https://github.com/xheisenbugx/GrandMentor/pull/32) |
| Puzzle Rush (3/5 min, Survival, 3 strikes) | `#/puzzles/rush` | `ui/puzzles/RushScreen.kt` | [#32](https://github.com/xheisenbugx/GrandMentor/pull/32) |
| Puzzle Battle vs bot (P2) | — | not in the web app either | n/a |
| Courses list by category | `#/learn` | `ui/learn/LearnScreen.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| Course detail (lessons + checkmarks) | `#/learn/:courseId` | `ui/learn/LearnScreen.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| Interactive lesson step player | `#/learn/:c/:l` | `ui/learn/LessonScreen.kt`, `LessonPlayer.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| Openings library (search, side, level) | `#/openings` | `ui/openings/OpeningsScreen.kt` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34) |
| Opening detail: line, ideas, traps, play through, practice | `#/openings/:id` | `ui/openings/OpeningDetail.kt` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34) |
| Opening explorer (book continuations) | `#/openings/:id`, `#/analysis` | `ui/openings/OpeningDetail.kt`, `ui/analysis/AnalysisScreen.kt` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34), [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Opening practice (from memory) | `#/openings/:id` | `ui/openings/OpeningDetailModel.kt`; vs bot via `ui/play/` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34), [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |
| Endgame drills list | `#/endgames` | `ui/endgames/EndgamesScreen.kt` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34) |
| Endgame drill vs engine | `#/endgames/:id` | `ui/endgames/EndgameDrillModel.kt` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34) |
| Game library (filters, search, favourite, tags, notes) | `#/library` | `ui/library/LibraryScreen.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| PGN import / export | `#/library` | `ui/library/LibraryScreen.kt` (Android file picker) | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Stats / insights | `#/profile`, `#/insights` | `ui/profile/`, `ui/insights/` | [#33](https://github.com/xheisenbugx/GrandMentor/pull/33) |
| Board/piece themes, sounds, coords, dots, animation, auto-queen, notation, dark/light | `#/settings` | `ui/settings/SettingsScreen.kt` | [#29](https://github.com/xheisenbugx/GrandMentor/pull/29), [#30](https://github.com/xheisenbugx/GrandMentor/pull/30) |
| Coordinates trainer | `#/drills` | `ui/learn/DrillsScreen.kt`, `DrillGame.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| "Basics" star stages | `#/learn/basics/…` | `ui/learn/LessonPlayer.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| Local 2-player pass-and-play | `#/local` | `ui/play/LocalScreen.kt` | [#37](https://github.com/xheisenbugx/GrandMentor/pull/37) |

Pages beyond FEATURES.md §2 that the web has, also ported:
| Web page | Android | PR |
|---|---|---|
| Repertoire (`#/repertoire`) | `ui/repertoire/` | [#34](https://github.com/xheisenbugx/GrandMentor/pull/34) |
| My mistakes, weekly puzzle set | `ui/puzzles/MistakesScreen.kt`, `WeeklyScreen.kt` | [#32](https://github.com/xheisenbugx/GrandMentor/pull/32) |
| Classic games (`#/classics`) | `ui/learn/ClassicsScreen.kt`, `ClassicPlayer.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| First week (`#/start`) | `ui/learn/StartScreen.kt`, `FirstWeek.kt` | [#38](https://github.com/xheisenbugx/GrandMentor/pull/38) |
| Position editor (`#/editor`) | `ui/analysis/EditorScreen.kt` | [#36](https://github.com/xheisenbugx/GrandMentor/pull/36) |
| Backup / restore (Settings → Your data) | `ui/settings/` | [#33](https://github.com/xheisenbugx/GrandMentor/pull/33) |

Not applicable on Android: phone pairing and LAN sync (the app has no server for another device to reach;
backup/restore covers moving data), keyboard shortcuts without a hardware keyboard, hover previews
(press-and-hold instead), URL sync.
