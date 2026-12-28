# Helios logger

*Magyarul: [README.hu.md](README.hu.md)*

Reads the four temperatures of the ventilation unit every 5 minutes and writes them to InfluxDB 2. It **only reads**: the program contains no code that could change a setting. It uses about 0.5 MB of memory, and so does the image on disk.

| Name in InfluxDB | Variable | Meaning |
|---|---|---|
| `Helios kulso` | `v00104` | outdoor air |
| `Helios befujt` | `v00105` | supply air |
| `Helios elszivott` | `v00107` | extract air |
| `Helios kidobott` | `v00106` | exhaust air |

The format is the same as that of the ESP32 sensors: measurement `environment`, tag `name`, field `temperature`.

## Setup

1. In the InfluxDB UI, create an API token that can **only write** to the bucket. Do not use the admin token.
2. `cp .env.example .env`, then fill in `.env`. Git ignores this file.
3. Start it in this folder:

```sh
docker compose up -d --build   # start, or update after git pull
docker compose logs -f         # what it is doing
docker compose down            # stop
```

After changing `.env`, run `docker compose up -d` again.

## When something fails

- **The unit does not answer or is busy:** it retries, then skips the values it could not read. It never invents a value.
- **InfluxDB is unreachable:** it keeps up to one day of readings in memory and sends them later with their original time. They are lost if the container restarts.

## Tests

They run against a simulated unit; Rust does not have to be installed:

```sh
docker run --rm -v "$PWD":/app:ro -w /app -e CARGO_TARGET_DIR=/tmp/target rust:1-alpine cargo test --locked
```
