# PAC-MAN Android — versione ampliata

Gioco arcade 2D realizzato in Kotlin puro, senza dipendenze esterne.

## Funzioni
- Menu iniziale, pausa, game over e schermate di completamento.
- 3 labirinti/livelli con velocità crescente.
- Palline, super-palline e modalità potenziata temporanea.
- 4 fantasmi con inseguimento semplice e comportamento evasivo durante il potenziamento.
- Punteggio, vite e record salvato sul dispositivo.
- Effetti sonori sintetizzati dal dispositivo.
- Controlli touch tramite swipe; tocca la fascia superiore per mettere in pausa.

## Requisiti
- Android Studio recente
- JDK 17
- Android SDK Platform 35
- Gradle 8.9 (il workflow GitHub Actions lo configura automaticamente)

## Creare l'APK in Android Studio
1. Apri questa cartella in Android Studio.
2. Attendi la sincronizzazione del progetto.
3. Se richiesto, installa Android SDK Platform 35.
4. Seleziona **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. Il file sarà in `app/build/outputs/apk/debug/app-debug.apk`.

## Creare l'APK automaticamente
Il workflow `.github/workflows/android.yml` costruisce l'APK a ogni push sul branch `main`, oppure manualmente dalla scheda **Actions** di GitHub. Al termine scarica l'artifact `pacman-debug-apk`.

Per distribuire pubblicamente l'app serve una build release firmata con una chiave privata personale; non condividere la chiave nel repository.
