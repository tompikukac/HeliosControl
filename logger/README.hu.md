# Helios naplózó

*In English: [README.md](README.md)*

5 percenként kiolvassa a szellőztető négy hőmérsékletét, és InfluxDB 2-be írja. **Csak olvas:** a programban nincs olyan kód, ami beállítást tudna módosítani. Nagyjából 0,5 MB memóriát használ, és az image is ekkora.

| Név az InfluxDB-ben | Változó | Jelentés |
|---|---|---|
| `Helios kulso` | `v00104` | külső levegő |
| `Helios befujt` | `v00105` | befújt levegő |
| `Helios elszivott` | `v00107` | elszívott levegő |
| `Helios kidobott` | `v00106` | kidobott levegő |

A formátum megegyezik az ESP32-érzékelőkével: `environment` mérés, `name` címke, `temperature` mező.

## Beüzemelés

1. Az InfluxDB felületén készíts egy API-tokent, ami **csak írni** tud, és csak a használt bucketbe. Ne az admin tokent használd.
2. `cp .env.example .env`, majd töltsd ki a `.env` fájlt. Ez nem kerül a gitbe.
3. Indítás ebben a mappában:

```sh
docker compose up -d --build   # indítás, vagy frissítés git pull után
docker compose logs -f         # mit csinál éppen
docker compose down            # leállítás
```

A `.env` módosítása után újra kell futtatni: `docker compose up -d`.

## Ha valami nem működik

- **A készülék nem válaszol vagy foglalt:** újrapróbálja, és ami így sem sikerül, azt kihagyja. Értéket soha nem talál ki.
- **Az InfluxDB nem elérhető:** legfeljebb egynapi mérést a memóriában tart, és később az eredeti időponttal pótolja. Ha közben a konténer újraindul, ezek elvesznek.

## Tesztek

Szimulált készülékkel futnak, és nem kell hozzájuk Rustot telepíteni:

```sh
docker run --rm -v "$PWD":/app:ro -w /app -e CARGO_TARGET_DIR=/tmp/target rust:1-alpine cargo test --locked
```
