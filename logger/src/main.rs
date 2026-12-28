//! A Helios szellőztető hőmérsékleteit írja rendszeresen InfluxDB-be. A készüléket csak olvassa.

mod helios;
mod influx;

use helios::{Client, Reading};
use influx::{Influx, Queue};
use std::env;
use std::process::ExitCode;
use std::thread::sleep;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const DAY: u64 = 24 * 60 * 60;

struct Config {
    client: Client,
    influx: Influx,
    interval: u64,
}

impl Config {
    fn load(get: impl Fn(&str) -> Option<String>) -> Result<Self, String> {
        let required = |name: &str| {
            get(name)
                .map(|value| value.trim().to_string())
                .filter(|value| !value.is_empty())
                .ok_or(format!("hiányzó beállítás: {name}"))
        };
        let address = required("HELIOS_ADDRESS")?;
        let interval = match required("INTERVAL_SECONDS") {
            Ok(text) => text
                .parse()
                .ok()
                .filter(|seconds| (10..=DAY).contains(seconds))
                .ok_or(format!("INTERVAL_SECONDS: 10 és {DAY} közötti szám legyen"))?,
            Err(_) => 300,
        };
        Ok(Config {
            client: Client {
                address: if address.contains(':') { address } else { format!("{address}:502") },
                retry_delay: Duration::from_millis(250),
            },
            influx: Influx::new(
                &required("INFLUX_URL")?,
                &required("INFLUX_ORG")?,
                &required("INFLUX_BUCKET")?,
                &required("INFLUX_TOKEN")?,
            )?,
            interval,
        })
    }
}

fn main() -> ExitCode {
    match Config::load(|name| env::var(name).ok()) {
        Ok(config) => run(config),
        Err(e) => {
            eprintln!("HIBA: {e}");
            ExitCode::FAILURE
        }
    }
}

fn run(config: Config) -> ! {
    println!("HeliosLogger indul: {} olvasása {} másodpercenként", config.client.address, config.interval);
    // Legfeljebb egynapi mérés vár elküldésre.
    let mut queue = Queue::new((DAY / config.interval) as usize);
    let interval = Duration::from_secs(config.interval);
    loop {
        let started = Instant::now();
        let time = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs());
        let reading = config.client.read_temperatures();
        report(&reading);
        queue.push(&reading, time);
        if let Err(e) = queue.flush(&config.influx) {
            eprintln!("HIBA: {e}; elküldésre vár: {} mérés", queue.len());
        }
        sleep(interval.saturating_sub(started.elapsed()));
    }
}

fn report(reading: &Reading) {
    if !reading.values.is_empty() {
        let values: Vec<_> = reading.values.iter().map(|(name, value)| format!("{name:?}={value}")).collect();
        println!("{}", values.join(" "));
    }
    for error in &reading.errors {
        eprintln!("HIBA: {error}");
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn load(changes: &[(&str, &str)]) -> Result<Config, String> {
        Config::load(|name| {
            let base = [
                ("HELIOS_ADDRESS", "192.168.1.123"),
                ("INFLUX_URL", "http://influx:8086"),
                ("INFLUX_ORG", "o"),
                ("INFLUX_BUCKET", "b"),
                ("INFLUX_TOKEN", "t"),
            ];
            changes.iter().chain(&base).find(|(key, _)| *key == name).map(|(_, value)| value.to_string())
        })
    }

    #[test]
    fn defaults() {
        let config = load(&[]).unwrap();
        assert_eq!(config.client.address, "192.168.1.123:502");
        assert_eq!(config.interval, 300);
    }

    #[test]
    fn overrides_and_errors() {
        let config = load(&[("HELIOS_ADDRESS", "sim:5502"), ("INTERVAL_SECONDS", "60")]).unwrap();
        assert_eq!(config.client.address, "sim:5502");
        assert_eq!(config.interval, 60);
        assert_eq!(load(&[("INFLUX_TOKEN", " ")]).err().unwrap(), "hiányzó beállítás: INFLUX_TOKEN");
        assert!(load(&[("INTERVAL_SECONDS", "5")]).is_err());
        assert!(load(&[("INTERVAL_SECONDS", "x")]).is_err());
    }
}
