//! InfluxDB 2 írás sima HTTP-n, és a még el nem küldött mérések sora.

use crate::helios::{connect, Reading, Variable};
use std::collections::VecDeque;
use std::io::{self, BufRead, BufReader, Read, Write};
use std::time::Duration;

const TIMEOUT: Duration = Duration::from_secs(10);

/// Az ESP32-k formátuma, hogy a meglévő Grafana-nézetek változtatás nélkül mutassák.
fn line(variable: Variable, value: f64, time: u64) -> String {
    let name = match variable {
        Variable::Outdoor => "kulso",
        Variable::Supply => "befujt",
        Variable::Extract => "elszivott",
        Variable::Exhaust => "kidobott",
    };
    format!("environment,name=Helios\\ {name} temperature={value:.2} {time}\n")
}

pub struct Influx {
    /// `gép:port`
    address: String,
    path: String,
    token: String,
}

impl Influx {
    pub fn new(url: &str, org: &str, bucket: &str, token: &str) -> Result<Self, String> {
        let address = url
            .strip_prefix("http://")
            .ok_or("INFLUX_URL: csak http:// kezdetű cím használható")?
            .trim_end_matches('/');
        if address.is_empty() || address.contains(['/', '@', '?', ' ']) {
            return Err("INFLUX_URL: a cím alakja http://gép:port legyen".into());
        }
        if !token.bytes().all(|b| b.is_ascii_graphic()) {
            return Err("INFLUX_TOKEN: nem megengedett karakter van benne".into());
        }
        Ok(Influx {
            address: if address.contains(':') { address.into() } else { format!("{address}:80") },
            path: format!("/api/v2/write?org={}&bucket={}&precision=s", encode(org), encode(bucket)),
            token: token.into(),
        })
    }

    /// Elküldi a sorokat, és a válasz állapotkódját adja, hiba esetén a szövegével együtt.
    fn post(&self, body: &str) -> io::Result<(u16, String)> {
        let mut stream = connect(&self.address, TIMEOUT)?;
        write!(
            stream,
            "POST {} HTTP/1.1\r\nHost: {}\r\nAuthorization: Token {}\r\n\
             Content-Type: text/plain; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
            self.path, self.address, self.token, body.len()
        )?;
        let mut answer = BufReader::new(stream.take(4096));
        let mut status = String::new();
        answer.read_line(&mut status)?;
        let code = status
            .strip_prefix("HTTP/1.")
            .and_then(|rest| rest.split(' ').nth(1))
            .and_then(|code| code.parse().ok())
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "ez nem HTTP-válasz"))?;
        let mut details = Vec::new();
        if code != 204 {
            let _ = answer.read_to_end(&mut details); // csak a naplóhoz kell
        }
        let details = String::from_utf8_lossy(&details);
        let details = details.split_once("\r\n\r\n").map_or("", |(_, body)| body);
        Ok((code, details.split_whitespace().collect::<Vec<_>>().join(" ")))
    }
}

fn encode(text: &str) -> String {
    text.bytes()
        .map(|b| match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => (b as char).to_string(),
            _ => format!("%{b:02X}"),
        })
        .collect()
}

/// Az elküldésre váró mérések. Ha az InfluxDB nem elérhető, a legrégebbiek esnek ki.
pub struct Queue {
    batches: VecDeque<String>,
    capacity: usize,
}

impl Queue {
    pub fn new(capacity: usize) -> Self {
        Queue { batches: VecDeque::new(), capacity }
    }

    pub fn push(&mut self, reading: &Reading, time: u64) {
        if reading.values.is_empty() {
            return;
        }
        if self.batches.len() == self.capacity {
            self.batches.pop_front();
        }
        self.batches
            .push_back(reading.values.iter().map(|&(variable, value)| line(variable, value, time)).collect());
    }

    pub fn len(&self) -> usize {
        self.batches.len()
    }

    /// Mindent elküld egy kérésben. Hibánál megtartja a sort, kivéve, ha az adat a hibás:
    /// azt a szerver később sem fogadná el, és a többit is feltartaná.
    pub fn flush(&mut self, influx: &Influx) -> Result<(), String> {
        if self.batches.is_empty() {
            return Ok(());
        }
        let body: String = self.batches.iter().map(String::as_str).collect();
        match influx.post(&body) {
            Ok((200..=299, _)) => {
                self.batches.clear();
                Ok(())
            }
            Ok((code @ (400 | 413 | 422), details)) => {
                self.batches.clear();
                Err(format!("az InfluxDB hibásnak tartja az adatot, eldobva ({code}): {details}"))
            }
            Ok((code, details)) => Err(format!("az InfluxDB elutasította az írást ({code}): {details}")),
            Err(e) => Err(format!("az InfluxDB nem elérhető: {e}")),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::thread::{self, JoinHandle};

    fn reading(value: f64) -> Reading {
        Reading { values: vec![(Variable::Outdoor, value), (Variable::Exhaust, 8.0)], errors: vec![] }
    }

    /// Egyetlen kérést fogad, és a megadott választ adja; a kérést visszaadja.
    fn server(answer: &'static str) -> (Influx, JoinHandle<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}/", listener.local_addr().unwrap());
        let handle = thread::spawn(move || {
            let mut reader = BufReader::new(listener.accept().unwrap().0);
            let mut request = String::new();
            let mut length = 0;
            loop {
                let mut line = String::new();
                reader.read_line(&mut line).unwrap();
                if let Some(value) = line.strip_prefix("Content-Length: ") {
                    length = value.trim().parse().unwrap();
                }
                request += &line;
                if line == "\r\n" {
                    break;
                }
            }
            let mut body = vec![0; length];
            reader.read_exact(&mut body).unwrap();
            reader.get_mut().write_all(answer.as_bytes()).unwrap();
            request + &String::from_utf8(body).unwrap()
        });
        (Influx::new(&url, "sz lab", "esp32", "titok==").unwrap(), handle)
    }

    #[test]
    fn sends_esp32_format_and_empties_queue() {
        let (influx, handle) = server("HTTP/1.1 204 No Content\r\n\r\n");
        let mut queue = Queue::new(10);
        queue.push(&reading(-5.3), 1000);
        queue.push(&reading(7.0), 1300);
        queue.flush(&influx).unwrap();
        assert_eq!(queue.len(), 0);
        let request = handle.join().unwrap();
        assert!(request.starts_with("POST /api/v2/write?org=sz%20lab&bucket=esp32&precision=s HTTP/1.1\r\n"));
        assert!(request.contains("\r\nAuthorization: Token titok==\r\n"));
        assert!(request.ends_with(
            "\r\n\r\nenvironment,name=Helios\\ kulso temperature=-5.30 1000\n\
             environment,name=Helios\\ kidobott temperature=8.00 1000\n\
             environment,name=Helios\\ kulso temperature=7.00 1300\n\
             environment,name=Helios\\ kidobott temperature=8.00 1300\n"
        ));
    }

    #[test]
    fn keeps_data_when_refused_or_unreachable() {
        let mut queue = Queue::new(10);
        queue.push(&reading(1.0), 1);
        let (influx, _handle) = server("HTTP/1.1 401 Unauthorized\r\nX-Version: 2\r\n\r\n{\"code\":\"unauthorized\"}");
        let error = queue.flush(&influx).unwrap_err();
        assert!(error.contains("401") && error.contains("unauthorized") && !error.contains("titok"));
        let nobody = Influx::new("http://127.0.0.1:1", "o", "b", "t").unwrap();
        assert!(queue.flush(&nobody).is_err());
        assert_eq!(queue.len(), 1);
    }

    #[test]
    fn drops_data_the_server_calls_invalid() {
        let mut queue = Queue::new(10);
        queue.push(&reading(1.0), 1);
        assert!(queue.flush(&server("HTTP/1.1 400 Bad Request\r\n\r\n").0).is_err());
        assert_eq!(queue.len(), 0);
    }

    #[test]
    fn full_queue_drops_oldest_and_ignores_empty() {
        let mut queue = Queue::new(2);
        queue.push(&Reading::default(), 0);
        assert_eq!(queue.len(), 0);
        (1..=3).for_each(|time| queue.push(&reading(1.0), time));
        assert_eq!(queue.len(), 2);
        assert!(queue.batches[0].ends_with(" 2\n"));
    }

    #[test]
    fn rejects_bad_settings() {
        for url in ["https://a:1", "a:1", "http://", "http://a:1/x"] {
            assert!(Influx::new(url, "o", "b", "t").is_err(), "{url}");
        }
        assert!(Influx::new("http://a:1", "o", "b", "t\r\nX: 1").is_err());
    }
}
