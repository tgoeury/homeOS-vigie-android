# homeOS — Vigie (Android)

Application Android de **Vigie**, le module homeOS qui veille sur le logement : état des
capteurs, mode Absent, alertes, et **classification par balayage** des situations signalées
par le modèle (à gauche anormal, à droite normal, vers le haut passer).

Elle parle au service de Vigie (dépôt `homeOS-vigie-server`) par son API REST. Rien ne sort
du réseau local : pas de Firebase ; hors du domicile, l'application passe par le VPN.

| | |
|---|---|
| Langage | Kotlin, Jetpack Compose (Material 3) |
| Cible | Android 17 (`compileSdk` / `targetSdk` 37), `minSdk` 33 |
| Réseau | Retrofit + OkHttp + `kotlinx.serialization` |
| Hors ligne | Room (classifications gardées et rejouées), WorkManager, DataStore |

## Installer

```bash
./gradlew assembleDebug          # JDK 17 : JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 si besoin
adb install app/build/outputs/apk/debug/app-debug.apk
```

Sur un tag `vX.Y.Z`, la CI publie un APK signé en release si le dépôt fournit un keystore
(secrets `VIGIE_KEYSTORE_BASE64`, `VIGIE_KEYSTORE_PASSWORD`, `VIGIE_KEY_ALIAS`,
`VIGIE_KEY_PASSWORD`).

## Appairer

Dans la page web de Vigie, **Paramètres → Jetons d'accès** : crée un jeton **Application**.
Un QR code s'affiche (lien `vigie://pair?url=…&token=…`) ; scanne-le depuis l'application,
ou saisis l'adresse et le jeton à la main. À la première connexion, Android 17 demande
l'**accès au réseau local** : sans lui, le téléphone ne peut pas joindre le service.

L'application affiche les mesures (température du réfrigérateur…) avec l'heure du dernier
relevé, signale en rouge un détecteur de sécurité actif, et distingue menaces, rappels et
capteurs muets dans les alertes.

## Contrat d'API

Les modèles réseau (`app/src/main/java/io/github/tgoeury/vigie/data/Models.kt`) sont écrits à
la main d'après le contrat `openapi.json` du dépôt serveur. Une évolution de l'API se
reporte ici dans la foulée ; la spécification détaillée de l'application est la §13 de
`GUIDELINES.md`, dans la documentation de Vigie (dossier `docs/` voisin).

## Structure

```
app/src/main/java/io/github/tgoeury/vigie/
├── data/      API, modèles, appairage, stockage, permission réseau local
├── ui/        écrans : appairage, capteurs, classification, alertes, réglages ; thème
├── work/      synchronisation en arrière-plan (file hors ligne)
├── MainActivity.kt
└── VigieApplication.kt
```

## Tests

```bash
./gradlew testDebugUnitTest lintDebug    # sur 8 Go : --no-daemon -Dorg.gradle.jvmargs=-Xmx1g
```

## Licence

Apache-2.0, comme les autres modules homeOS.
