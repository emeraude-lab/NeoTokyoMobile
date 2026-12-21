# NeoTokyo Ace — Version Mobile Android (Kotlin)

Version mobile native de **NeoTokyo Ace** codée en **Kotlin + Android SDK (`SurfaceView` 60 FPS + `SoundPool`)** avec les mêmes graphismes Neo-Tokyo, sprites détourés, explosions animées et effets sonores WAV que la version PC.

## Commandes tactiles (mode paysage)

- **Glisser le doigt** sur l'écran : piloter le chasseur (le tir est automatique pour un confort mobile optimal).
- **Bouton `DASH`** (en bas à droite) : esquive rapide avec invincibilité et rémanences.
- **Bouton `OD`** (en bas à droite) : *Sakura Overdrive* une fois à 100 % (détruit tous les tirs ennemis et inflige de gros dégâts).
- **Boutons `II` / `ON`** (en haut à droite) : pause et activation/coupure du son.

## Compiler en `.apk` avec GitHub Actions

1. Crée un nouveau dépôt GitHub (par exemple `NeoTokyo-Android`).
2. Décompresse cette archive et envoie **tout son contenu** à la racine du dépôt (y compris `.github/workflows/build-apk.yml`).
3. Va dans l'onglet **Actions** → clique sur **Compiler NeoTokyoAce (.apk Android)**.
4. Une fois la coche verte affichée, descends dans **Artifacts** et télécharge **`NeoTokyoAce-Android-APK`**.
5. Décompresse le `.zip`, transfère `app-debug.apk` sur ton téléphone Android et installe-le (autorise *Sources inconnues* si demandé).
