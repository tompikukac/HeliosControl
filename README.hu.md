# Helios

[English](README.md) | **Magyar**

Android-app Helios KWL hővisszanyerős szellőztetők vezérléséhez, easyControls 2.x vezérlővel.

Az app közvetlenül a készülékkel beszél az otthoni hálózaton, Modbus TCP-n. Nincs hozzá szükség felhőre, regisztrációra vagy külön szerverre.

<p>
  <img src="docs/alaphelyzet.png" width="250" alt="Kezdőképernyő: fokozat, hőmérsékletek, szűrő, bypass">
  <img src="docs/booster-inditas.png" width="250" alt="Booster indítása: fokozat és időtartam">
  <img src="docs/booster-fut.png" width="250" alt="Futó booster: hátralévő idő és leállítás">
</p>

*A képek szimulált készülék adataival készültek.*

## Mit tud?

- **Fokozat:** 0–4 között állítható.
- **Booster:** választott fokozaton, 5–180 percig fut, a hátralévő idő követhető, és bármikor leállítható.
- **Hőmérsékletek:** külső, befújt, elszívott és kidobott levegő, valamint a számított hővisszanyerés.
- **Szűrő:** a következő cseréig hátralévő napok, csere után nyugtázható.
- **Bypass:** helyzet, időszak és hőfokhatárok.
- **Hibák:** a készülék hibái szövegesen, törlési lehetőséggel.
- **Állapot:** fordulatszám, előfűtő, üzemidő, firmware.
- Magyar és angol nyelv, világos és sötét mód, a telefon beállítása szerint.

## Mi kell hozzá?

- Helios KWL készülék easyControls 2.x vezérlővel, bekapcsolt Modbus TCP-vel. Az app 2.27-es firmware-rel van kipróbálva.
- Android 8.0 vagy újabb.
- A telefon ugyanazon a hálózaton legyen, mint a szellőztető.

A készülék IP-címe az appban, a jobb felső fogaskeréknél állítható be. Az alapértelmezett cím `192.168.1.123`.

## Biztonság

- **Az 502-es portot ne nyisd ki az internet felé.** A Modbus nem kér jelszót, így bárki vezérelhetné a készüléket.
- Az app szándékosan **nem írja a ventilátorok feszültségét** (`v00012`–`v00019`), és nincs benne gyári visszaállítás. Ezek elronthatják a beszabályozott légmennyiséget, ami nyílt égésterű készülék mellett szén-monoxid-veszélyt jelent.

## Fordítás

Android Studióban nyisd meg a projektet, vagy parancssorból:

```sh
./gradlew :app:assembleDebug       # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest   # tesztek
./gradlew :app:installDebug        # telepítés a csatlakoztatott telefonra
```

A tesztek szimulált készülékkel futnak, valódi szellőztető nem kell hozzájuk.

## Felépítés

Kotlin és Jetpack Compose, a forrás az `app/src/main/java/com/tompi/helioscontrol` mappában van.

| Hely | Feladat |
|---|---|
| `helios/` | Modbus-kliens és adattípusok, Android-függőség nélkül |
| `HeliosViewModel.kt` | állapot és műveleti sor |
| `ui/` | képernyők és színek |

A készülék a változókat szövegként, egyetlen közös pufferen át adja (például `v00104=5.3`). Ezért az app egyesével kérdez, minden válasznál ellenőrzi a változó nevét, és ütközéskor újrapróbálja. Ha egyszerre több program használja a készüléket, megjelenhet a „készülék foglalt” üzenet.

## Naplózó

A [`logger/`](logger/README.hu.md) mappában egy külön, csak olvasó Docker-program van, ami a hőmérsékleteket InfluxDB-be írja.

## Jogi megjegyzés

Magáncélú, nem hivatalos projekt. Nem áll kapcsolatban a Helios Ventilatoren céggel, a „Helios” név és az „easyControls” a jogtulajdonosáé. Használata saját felelősségre történik.
