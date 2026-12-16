# Compiler KBS DAMES

Prérequis : JDK 17, SDK Android (plateforme 36, build-tools 36.0.0), Gradle 8.14.3 (ou `./gradlew`).

```bash
cd dames
./gradlew :engine:test                 # tests du moteur
./gradlew :app:assembleRelease         # APK : app/build/outputs/apk/release/
./gradlew :app:bundleRelease           # AAB : app/build/outputs/bundle/release/
```

Sans SDK Android : `tools/run_engine_tests.sh` compile et teste le moteur seul.

GitHub Actions (`.github/workflows/dames.yml`) fait tout : tests, APK, AAB, contrôles de signature et
de permissions, parcours sur émulateurs Android 7, 9, 11 et 15 en mode avion, puis publication d'une
version si tous les parcours réussissent.

Images et sons : `python3 -I tools/make_assets.py LOGO.png .` (Pillow, NumPy, SciPy).
Défis : voir l'en-tête de `engine/src/test/kotlin/com/kbs/dames/engine/GenerateChallenges.kt`.
