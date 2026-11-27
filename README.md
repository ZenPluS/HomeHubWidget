# HomeHubWidget

Widget Android (Android 12 o successivo) con meteo, calendario e sveglia.
Il progetto Android e in `android/`; `preview/` contiene l'anteprima web.

Repository: [ZenPluS/HomeHubWidget](https://github.com/ZenPluS/HomeHubWidget).
APK: [ultima release](https://github.com/ZenPluS/HomeHubWidget/releases/latest).

## Release GitHub e aggiornamenti in app

La repository Git deve avere questa cartella come radice, in modo che GitHub
trovi `.github/workflows/release.yml`. La repository deve essere pubblica:
l'app non contiene token GitHub e non puo leggere release private.

### Prima configurazione

1. Crea/collega la repository GitHub e pubblica i sorgenti, inclusa `.github/`.
   Non aggiungere `android/local.properties`, directory di build, APK o chiavi:
   sono esclusi da `.gitignore`.
2. Prepara una **chiave di firma stabile**, conservata fuori dalla repository,
   con una copia di sicurezza. Non generarne una nuova per ogni release.
   Esempio con `keytool` del JDK (le password vengono chieste interattivamente):

   ```powershell
   keytool -genkeypair -keystore "$env:USERPROFILE\homehub-release.jks" -alias homehub -keyalg RSA -keysize 3072 -validity 10000
   ```

3. In GitHub > Settings > Secrets and variables > Actions crea questi secrets:

   | Secret | Contenuto |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | File keystore codificato in Base64 |
   | `ANDROID_KEYSTORE_PASSWORD` | Password del keystore |
   | `ANDROID_KEY_ALIAS` | Alias della chiave, es. `homehub` |
   | `ANDROID_KEY_PASSWORD` | Password della chiave |

   Puoi copiare il Base64 negli appunti senza stamparlo nei log:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\homehub-release.jks")) | Set-Clipboard
   ```

   Incollalo nel secret, poi svuota gli appunti. Non incollare chiavi o password
   nel codice, nelle issue o nelle chat.

4. Controlla che GitHub Actions sia abilitato e che le policy della repository
   consentano al workflow il permesso `contents: write`.
   Il workflow imposta da solo `GITHUB_REPOSITORY` (`owner/repo`) nell'APK.

**Migrazione dalla vecchia APK locale:** le build precedenti erano firmate con
la chiave debug locale. Android permette l'aggiornamento sul posto solo se la
firma rimane identica. Per una distribuzione pubblica e consigliata una nuova
chiave release: in quel caso serve disinstallare la vecchia app e installare
manualmente la prima release (si perdono le impostazioni e occorre riaggiungere
i widget). Per preservare l'installazione devi usare la stessa chiave originale,
non la chiave debug generata sul runner GitHub; valuta il rischio di mantenere
una chiave debug. Non disinstallare nulla senza aver scelto la strategia.
L'APK precedente non ha l'updater: la prima installazione con questa funzione
deve comunque essere manuale.

### Pubblicare una versione

Modifica `android/release.properties`:

```properties
versionCode=4
versionName=1.1.2
githubRepository=ZenPluS/HomeHubWidget
```

- Incrementa **sempre** `versionCode` rispetto a ogni versione gia distribuita.
- Usa un `versionName` stabile `X.Y.Z` e un tag corrispondente `vX.Y.Z`.
- `githubRepository` puo restare vuoto in CI. Per le build locali usa
  `githubRepository=TUO_UTENTE/TUA_REPO` oppure `-PgithubRepository=TUO_UTENTE/TUA_REPO`.

Dopo aver committato e inviato i sorgenti:

```powershell
git tag v1.1.2
git push origin v1.1.2
```

Il workflow esegue test e lint, crea e verifica l'APK firmato, prepara una release
draft con `HomeHubWidget.apk` e `update.json`, poi la pubblica come Latest.
La release diventa visibile all'app solo quando entrambi gli allegati sono presenti.
Se la pubblicazione fallisce lasciando una draft, controllala prima di riprovare:
il workflow non sovrascrive release gia esistenti. Non modificare allegati di
versioni pubblicate: distribuisci un nuovo tag con `versionCode` maggiore.

`update.json` viene generato dalla build, non scritto a mano: contiene versione
Android, application ID, minSdk, nome APK, dimensione e SHA-256.
Le note visibili nell'app provengono dal testo della release GitHub.

### Comportamento dell'app

- Controllo automatico all'apertura; durante la stessa sessione, al ritorno in
  primo piano controlla al massimo ogni 6 ore. Il controllo manuale e sempre
  disponibile in **Informazioni > Aggiornamenti app**.
- Un banner in cima alle impostazioni segnala una nuova versione stabile.
  Non sono notifiche di sistema in background e non serve il permesso notifiche.
- Scarica solo su richiesta, con avanzamento e annullamento. La rotazione
  mantiene l'operazione; chiudere definitivamente il processo interrompe il
  download, che va riavviato. Il file temporaneo viene sovrascritto al tentativo successivo.
- Verifica repository, dimensione, SHA-256, package ID, versione, minSdk e firma.
  Sono accettati solo APK con gli stessi certificati della build installata;
  la rotazione delle chiavi non e supportata.
- **Installa aggiornamento** apre il consenso Android per le sorgenti
  sconosciute, se necessario, e poi il programma di installazione di sistema.
  Non effettua installazioni silenziose. Se annulli, puoi riprovare dal banner.
- Errori di rete, limiti GitHub, release incomplete, firme diverse e permessi
  negati sono mostrati nell'app. Non serve alcun servizio esterno oltre a GitHub.

### Build locale

Servono JDK 21 (richiesto dai test Robolectric su Android 16) e Android SDK 36;
imposta `JAVA_HOME` e `ANDROID_HOME` oppure
`android/local.properties` per l'SDK. Per una build di sviluppo:

```powershell
Set-Location android
.\gradlew.bat testDebugUnitTest assembleDebug
```

Senza repository configurata l'app indica esplicitamente che gli aggiornamenti
non sono configurati. Le release invece richiedono repository e firma, senza
ripiegare automaticamente sulla chiave debug:

```powershell
$env:ANDROID_KEYSTORE_PATH = "$env:USERPROFILE\homehub-release.jks"
$env:ANDROID_KEY_ALIAS = "homehub"
# Imposta ANDROID_KEYSTORE_PASSWORD e ANDROID_KEY_PASSWORD nell'ambiente locale,
# senza salvare i valori nel codice o nella cronologia dei comandi.
.\gradlew.bat -PgithubRepository=TUO_UTENTE/TUA_REPO testDebugUnitTest lintRelease prepareRelease
```

I due allegati da pubblicare sono in `android/app/build/github-release/`.
Prima della prima pubblicazione verifica su un telefono anche il consenso alle
sorgenti sconosciute, l'annullamento dell'installer e l'aggiornamento tra due APK
firmati con la stessa chiave.

I test JVM controllano metadati e verifica APK su API 31 e 36. I test FileProvider
girano su Linux nel workflow; su Windows sono saltati perche AndroidX usa
separatori di percorso Android/Linux.

### Chiave locale del maintainer

La chiave dedicata di questa repository e conservata fuori dai sorgenti in
`%USERPROFILE%\.android\homehub-release\homehub-release.jks`.
La password e in `signing-credential.xml` nella stessa cartella, protetta con
DPAPI per l'utente Windows corrente. Non e un backup portabile: conserva anche
una copia sicura del keystore e della password in un gestore di password.
Non pubblicare questi file e non rigenerare la chiave per le release successive.
I quattro secrets Actions sono gia configurati sulla repository originale.

Per una release locale sullo stesso account Windows:

```powershell
$signing = Import-Clixml "$env:USERPROFILE\.android\homehub-release\signing-credential.xml"
$env:ANDROID_KEYSTORE_PATH = "$env:USERPROFILE\.android\homehub-release\homehub-release.jks"
$env:ANDROID_KEYSTORE_PASSWORD = $signing.GetNetworkCredential().Password
$env:ANDROID_KEY_ALIAS = $signing.UserName
$env:ANDROID_KEY_PASSWORD = $signing.GetNetworkCredential().Password
try {
    # Dalla cartella android
    .\gradlew.bat lintRelease prepareRelease
} finally {
    Remove-Item Env:ANDROID_KEYSTORE_PATH, Env:ANDROID_KEYSTORE_PASSWORD, Env:ANDROID_KEY_ALIAS, Env:ANDROID_KEY_PASSWORD
    Remove-Variable signing
}
```
