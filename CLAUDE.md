# CLAUDE.md: TAK-PluginSuite-ATAK_ICU

Facts the code can't show. Layout and status: README.md and each tree's README.

## Framework
Plugin work follows the TAK-Template-AgentWorkspace framework: its root CLAUDE.md, plus
`templates/claude/CLAUDE.atak.md` for `ATAK5.x/` and `CLAUDE.wintak.md` for `WinTAK/`.
Run the template's secret-scan preflight and stage files by name before every commit.

## Shape
- `ATAK5.6/`, `ATAK5.7/`, `ATAK5.8/`, `ATAK5.9/`: one Gradle project per ATAK-CIV SDK
  (`ATAK_VERSION` 5.6.0 / 5.7.0 / 5.8.0 / 5.9.0 in `app/build.gradle`). A fix to one tree goes in
  all four unless the SDK APIs differ.
- `WinTAK/`: separate C# implementation (.NET Framework 4.8, x64, TakSdkVersion 5.6.0.151 by default).
  No code is shared with the ATAK trees, by design.

## Build environment
- Each ATAK tree reads `local.properties` (copy `local.properties.example`; gitignored):
  `sdk.path` and `takdev.plugin` point at the matching SDK. The 5.7 SDK extracts one folder
  deeper (`ATAK-CIV-5.7.0.7-SDK/ATAK-CIV-5.7.0.7-SDK`); 5.8 (`ATAK-CIV-5.8.0.4-SDK`) and 5.9
  (`ATAK-CIV-5.9.0.4-SDK`) are flat.
- ATAK: `cd ATAK5.x && ./gradlew :app:assembleCivDebug testCivDebugUnitTest`
- WinTAK: `WinTAK/ICUVideoStreamer.sln` in Visual Studio 2022. WinTAK DLLs come from
  `WinTakDir`, or for the default version from `WinTAK/libs/` (gitignored, never committed).
  One build per WinTAK version with `-p:WinTakSdkVersion=`; Release also makes the `.wpk`.
- WinTAK tests, any OS: `dotnet test WinTAK/ICUVideoStreamer.Tests`.
- `python build_submission_zip.py ATAK5.x` builds the submission zip.

## Versioning
- `PLUGIN_VERSION` in each `ATAK5.x/app/build.gradle` is kept identical across trees; it also
  derives `versionCode` (MDM upgrades depend on it rising). Add a CHANGELOG.md entry.
- WinTAK has its own version: `WpkVersion` in `WinTAK/ICUVideoStreamer.csproj` and
  `AssemblyVersion` in `Properties/AssemblyInfo.cs`; keep them the same.
- Bump PATCH only (3.2.1 -> 3.2.2) per build unless Jon asks otherwise.

## Never run without Jon asking
- Anything that pushes, tags, or publishes an APK, `.wpk` or submission zip.
- Never commit `local.properties`, `main.jar`, keystores, `WinTAK/libs/`, or built APKs.

## Done means
- `assembleCivDebug` and `testCivDebugUnitTest` pass for every touched `ATAK5.x` tree.
- `WinTAK/` builds in Release (x64) if touched.
- CHANGELOG.md updated; secret-scan preflight clean.
