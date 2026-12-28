//! Csak olvasó Helios easyControls 2.x kliens.
//!
//! A Modbus TCP fölött a változók ASCII szövegként mennek. Az olvasáshoz is el kell küldeni a
//! változó nevét, ezért kell a 16-os függvénykód. Értéket beállítani `név=érték` alakkal lehetne:
//! ilyet ez a modul nem tud előállítani, mert csak a [`Variable`] négy neve küldhető el.

use std::fmt;
use std::io::{self, Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::thread::sleep;
use std::time::Duration;

const UNIT_ID: u8 = 180;
const START_ADDRESS: u8 = 1;
const READ_REGISTERS: u8 = 3;
const WRITE_REGISTERS: u8 = 16;
/// Név (6) + '=' + érték (7) + lezáró nulla, két bájt regiszterenként, felfelé kerekítve.
const ANSWER_REGISTERS: u8 = 8;
/// A hiányzó érzékelőt ekkora érték jelzi.
const NO_SENSOR: f64 = 9999.0;
const TIMEOUT: Duration = Duration::from_secs(2);
const MAX_RETRIES: u32 = 2;
const ROUNDS: u32 = 3;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Variable {
    Outdoor,
    Supply,
    Extract,
    Exhaust,
}

impl Variable {
    pub const ALL: [Variable; 4] = [
        Variable::Outdoor,
        Variable::Supply,
        Variable::Extract,
        Variable::Exhaust,
    ];

    fn id(self) -> &'static str {
        match self {
            Variable::Outdoor => "v00104",
            Variable::Supply => "v00105",
            Variable::Exhaust => "v00106",
            Variable::Extract => "v00107",
        }
    }
}

#[derive(Debug)]
pub enum Error {
    /// A kapcsolat nem jött létre vagy megszakadt.
    Connection(io::Error),
    /// A válasz nem használható.
    Answer(String),
}

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter) -> fmt::Result {
        match self {
            Error::Connection(e) => write!(f, "nincs kapcsolat a készülékkel: {e}"),
            Error::Answer(text) => f.write_str(text),
        }
    }
}

impl From<io::Error> for Error {
    fn from(e: io::Error) -> Self {
        Error::Connection(e)
    }
}

/// Egy mérés: ami nem sikerült, vagy amihez nincs érzékelő, az kimarad.
#[derive(Default)]
pub struct Reading {
    pub values: Vec<(Variable, f64)>,
    pub errors: Vec<String>,
}

pub struct Client {
    pub address: String,
    pub retry_delay: Duration,
}

impl Client {
    /// Végigolvassa a hőmérsékleteket. Ami nem sikerült, azt új kapcsolattal újrapróbálja.
    pub fn read_temperatures(&self) -> Reading {
        let mut reading = Reading::default();
        let mut missing = Variable::ALL.to_vec();
        for round in 0..ROUNDS {
            if round > 0 {
                sleep(self.retry_delay * 8 * round);
            }
            reading.errors.clear();
            missing = self.read_round(&missing, &mut reading);
            if missing.is_empty() {
                break;
            }
        }
        reading
    }

    /// Egy kapcsolaton olvas, és visszaadja, mi maradt ki.
    fn read_round(&self, wanted: &[Variable], reading: &mut Reading) -> Vec<Variable> {
        let mut session = match Session::open(&self.address, self.retry_delay) {
            Ok(session) => session,
            Err(e) => {
                reading.errors.push(e.to_string());
                return wanted.to_vec();
            }
        };
        let mut missing = Vec::new();
        for (index, &variable) in wanted.iter().enumerate() {
            match session.read_temperature(variable) {
                Ok(Some(value)) => reading.values.push((variable, value)),
                Ok(None) => {} // nincs ilyen érzékelő
                Err(Error::Answer(text)) => {
                    reading.errors.push(text);
                    missing.push(variable);
                }
                Err(e) => {
                    reading.errors.push(e.to_string());
                    missing.extend(&wanted[index..]);
                    break;
                }
            }
        }
        missing
    }
}

struct Session {
    stream: TcpStream,
    transaction: u16,
    retry_delay: Duration,
}

impl Session {
    fn open(address: &str, retry_delay: Duration) -> Result<Self, Error> {
        let stream = connect(address, TIMEOUT)?;
        Ok(Session { stream, transaction: 0, retry_delay })
    }

    fn read_temperature(&mut self, variable: Variable) -> Result<Option<f64>, Error> {
        let text = self.read(variable)?;
        match text.parse::<f64>() {
            Ok(value) if value.is_finite() => Ok(Some(value).filter(|v| *v < NO_SENSOR)),
            _ => Err(Error::Answer(format!("érvénytelen érték: {}={text:?}", variable.id()))),
        }
    }

    /// A készülékben egyetlen közös puffer van. Ha a név elküldése és az olvasás közé másik
    /// kliens ékelődik, az ő változója jön vissza, ezért a nevet mindig ellenőrizni kell.
    fn read(&mut self, variable: Variable) -> Result<String, Error> {
        for attempt in 0..=MAX_RETRIES {
            if attempt > 0 {
                sleep(self.retry_delay);
            }
            self.select(variable)?;
            let answer = self.receive()?;
            if let Some((name, value)) = answer.split_once('=') {
                if name == variable.id() {
                    return Ok(value.trim().to_string());
                }
            }
        }
        Err(Error::Answer(format!("{}: a készülék foglalt, másik program is használja", variable.id())))
    }

    /// Megmondja a készüléknek, melyik változót kérjük. Értéket nem küld.
    fn select(&mut self, variable: Variable) -> Result<(), Error> {
        let mut request = vec![WRITE_REGISTERS, 0, START_ADDRESS, 0, 4, 8];
        request.extend(variable.id().bytes());
        request.extend([0, 0]);
        self.exchange(&request).map(|_| ())
    }

    fn receive(&mut self) -> Result<String, Error> {
        let answer = self.exchange(&[READ_REGISTERS, 0, START_ADDRESS, 0, ANSWER_REGISTERS])?;
        match answer.get(1) {
            Some(&length) if length as usize == answer.len() - 2 => {}
            _ => return Err(Error::Answer("hibás hosszúságú válasz a készüléktől".into())),
        }
        let text = answer[2..].split(|b| *b == 0).next().unwrap_or_default();
        Ok(String::from_utf8_lossy(text).into_owned())
    }

    /// Elküld egy kérést, és a válasz törzsét adja vissza a függvénykóddal kezdve.
    fn exchange(&mut self, request: &[u8]) -> Result<Vec<u8>, Error> {
        self.transaction = self.transaction.wrapping_add(1);
        let [high, low] = self.transaction.to_be_bytes();
        let mut message = vec![high, low, 0, 0, 0, request.len() as u8 + 1, UNIT_ID];
        message.extend(request);
        self.stream.write_all(&message)?;

        let mut header = [0; 7];
        self.stream.read_exact(&mut header)?;
        let length = u16::from_be_bytes([header[4], header[5]]);
        // Rossz keretezés vagy idegen válasz után a kapcsolat nem folytatható.
        if header[..4] != message[..4] || !(3..=254).contains(&length) {
            return Err(io::Error::new(io::ErrorKind::InvalidData, "nem a kéréshez tartozó válasz").into());
        }
        let mut answer = vec![0; length as usize - 1];
        self.stream.read_exact(&mut answer)?;
        if answer[0] != request[0] {
            return Err(Error::Answer(format!("a készülék elutasította a kérést (Modbus-hiba: {})", answer[1])));
        }
        Ok(answer)
    }
}

/// Kapcsolódás időkorláttal; több cím esetén az első működőhöz.
pub fn connect(address: &str, timeout: Duration) -> io::Result<TcpStream> {
    let mut last = io::Error::new(io::ErrorKind::NotFound, "ismeretlen cím");
    for target in address.to_socket_addrs()? {
        match TcpStream::connect_timeout(&target, timeout) {
            Ok(stream) => {
                stream.set_read_timeout(Some(timeout))?;
                stream.set_write_timeout(Some(timeout))?;
                stream.set_nodelay(true)?;
                return Ok(stream);
            }
            Err(e) => last = e,
        }
    }
    Err(last)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::sync::{Arc, Mutex};
    use std::thread;

    /// Szimulált készülék; a `fault` az adott sorszámú (1-től) olvasás válaszát cserélheti le.
    fn fake(fault: fn(usize, &str) -> Option<Fault>) -> (Client, Arc<Mutex<Vec<String>>>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = listener.local_addr().unwrap().to_string();
        let received = Arc::new(Mutex::new(Vec::new()));
        let log = received.clone();
        thread::spawn(move || {
            let mut reads = 0;
            for stream in listener.incoming() {
                let mut stream = stream.unwrap();
                let mut name = String::new();
                let mut header = [0; 7];
                while stream.read_exact(&mut header).is_ok() {
                    assert_eq!(header[6], UNIT_ID);
                    let mut body = vec![0; header[5] as usize - 1];
                    stream.read_exact(&mut body).unwrap();
                    let answer = if body[0] == WRITE_REGISTERS {
                        name = String::from_utf8(body[6..].to_vec()).unwrap();
                        log.lock().unwrap().push(name.clone());
                        name = name.trim_end_matches('\0').to_string();
                        body[..5].to_vec()
                    } else {
                        reads += 1;
                        let normal = match name.as_str() {
                            "v00104" => "v00104=-5.3",
                            "v00105" => "v00105=18.9",
                            "v00106" => "v00106=8.0",
                            _ => "v00107=21.4",
                        };
                        let text = match fault(reads, &name) {
                            Some(Fault::Drop) => break,
                            Some(Fault::Text(text)) => text,
                            None => normal,
                        };
                        let mut data = text.as_bytes().to_vec();
                        data.resize(16, 0);
                        [vec![3, 16], data].concat()
                    };
                    header[5] = answer.len() as u8 + 1;
                    stream.write_all(&header).unwrap();
                    stream.write_all(&answer).unwrap();
                }
            }
        });
        (Client { address, retry_delay: Duration::from_millis(1) }, received)
    }

    enum Fault {
        Drop,
        Text(&'static str),
    }

    const FULL: [(Variable, f64); 4] = [
        (Variable::Outdoor, -5.3),
        (Variable::Supply, 18.9),
        (Variable::Extract, 21.4),
        (Variable::Exhaust, 8.0),
    ];

    #[test]
    fn reads_all_and_sends_only_names() {
        let (client, received) = fake(|_, _| None);
        let reading = client.read_temperatures();
        assert_eq!(reading.values, FULL);
        assert!(reading.errors.is_empty());
        assert_eq!(
            *received.lock().unwrap(),
            ["v00104\0\0", "v00105\0\0", "v00107\0\0", "v00106\0\0"]
        );
    }

    #[test]
    fn collision_is_retried() {
        let (client, _) = fake(|n, _| (n <= 2).then_some(Fault::Text("v00102=3")));
        assert_eq!(client.read_temperatures().values, FULL);
    }

    #[test]
    fn permanent_collision_skips_only_that_value() {
        let (client, _) = fake(|_, name| (name == "v00105").then_some(Fault::Text("v00102=3")));
        let reading = client.read_temperatures();
        assert_eq!(reading.values, [FULL[0], FULL[2], FULL[3]]);
        assert_eq!(reading.errors.len(), 1);
    }

    #[test]
    fn dropped_connection_continues_without_duplicates() {
        let (client, _) = fake(|n, _| (n == 3).then_some(Fault::Drop));
        let reading = client.read_temperatures();
        assert_eq!(reading.values, FULL);
        assert!(reading.errors.is_empty());
    }

    #[test]
    fn missing_sensor_is_skipped_silently() {
        let (client, received) = fake(|_, name| (name == "v00104").then_some(Fault::Text("v00104=9999.0")));
        let reading = client.read_temperatures();
        assert_eq!(reading.values, FULL[1..]);
        assert!(reading.errors.is_empty());
        assert_eq!(received.lock().unwrap().len(), 4);
    }

    #[test]
    fn invalid_values_are_never_returned() {
        for text in ["v00104=", "v00104=NaN", "v00104=inf", "v00104=abc"] {
            // a szál csak 'static adatot kaphat, ezért külön függvények
            let fault: fn(usize, &str) -> Option<Fault> = match text {
                "v00104=" => |_, n| (n == "v00104").then_some(Fault::Text("v00104=")),
                "v00104=NaN" => |_, n| (n == "v00104").then_some(Fault::Text("v00104=NaN")),
                "v00104=inf" => |_, n| (n == "v00104").then_some(Fault::Text("v00104=inf")),
                _ => |_, n| (n == "v00104").then_some(Fault::Text("v00104=abc")),
            };
            let reading = fake(fault).0.read_temperatures();
            assert_eq!(reading.values, FULL[1..], "{text}");
            assert_eq!(reading.errors.len(), 1);
        }
    }

    #[test]
    fn unreachable_device_gives_error() {
        let client = Client { address: "127.0.0.1:1".into(), retry_delay: Duration::from_millis(1) };
        let reading = client.read_temperatures();
        assert!(reading.values.is_empty());
        assert_eq!(reading.errors.len(), 1);
    }
}
