#include <DHT.h>

constexpr uint8_t DHT_PIN = 2;
constexpr uint8_t DHT_TYPE = DHT11;
constexpr uint32_t SAMPLE_INTERVAL_MS = 2000;

DHT sensor(DHT_PIN, DHT_TYPE);
uint64_t sampleSequence = 0;
uint32_t nextSampleAtMillis = 0;
uint32_t lastMillis = 0;
uint64_t millisEpoch = 0;

uint16_t crc16Ccitt(const char *text) {
  uint16_t crc = 0xFFFF;
  while (*text) {
    crc ^= static_cast<uint16_t>(static_cast<uint8_t>(*text++)) << 8;
    for (uint8_t bit = 0; bit < 8; ++bit) {
      crc = (crc & 0x8000) ? static_cast<uint16_t>((crc << 1) ^ 0x1021) : static_cast<uint16_t>(crc << 1);
    }
  }
  return crc;
}

void formatUnsigned64(uint64_t value, char *destination, size_t capacity) {
  if (capacity == 0) return;
  char reversed[21];
  uint8_t digits = 0;
  do {
    reversed[digits++] = static_cast<char>('0' + value % 10);
    value /= 10;
  } while (value != 0 && digits < sizeof(reversed));
  uint8_t outputLength = digits < capacity - 1 ? digits : capacity - 1;
  for (uint8_t i = 0; i < outputLength; ++i) destination[i] = reversed[digits - i - 1];
  destination[outputLength] = '\0';
}

uint64_t monotonicMillis() {
  const uint32_t currentMillis = millis();
  if (currentMillis < lastMillis) millisEpoch += (1ULL << 32);
  lastMillis = currentMillis;
  return millisEpoch + currentMillis;
}

void setup() {
  Serial.begin(115200);
  sensor.begin();
  nextSampleAtMillis = millis();
  lastMillis = nextSampleAtMillis;
}

void loop() {
  const uint32_t now = millis();
  if (static_cast<int32_t>(now - nextSampleAtMillis) < 0) return;
  nextSampleAtMillis += SAMPLE_INTERVAL_MS;
  if (static_cast<int32_t>(millis() - nextSampleAtMillis) >= 0) {
    nextSampleAtMillis = millis() + SAMPLE_INTERVAL_MS;
  }

  const uint64_t sequence = sampleSequence++;
  const uint64_t capturedAtMillis = monotonicMillis();
  const float humidity = sensor.readHumidity();
  const float temperature = sensor.readTemperature();

  char sequenceText[21];
  char uptimeText[21];
  formatUnsigned64(sequence, sequenceText, sizeof(sequenceText));
  formatUnsigned64(capturedAtMillis, uptimeText, sizeof(uptimeText));
  char payload[80];
  if (isnan(humidity) || isnan(temperature)) {
    snprintf(payload, sizeof(payload), "NMBX1,%s,%s,ERR", sequenceText, uptimeText);
  } else {
    snprintf(payload, sizeof(payload), "NMBX1,%s,%s,%d,%d",
             sequenceText, uptimeText,
             static_cast<int>(lround(temperature)),
             static_cast<int>(lround(humidity)));
  }
  const uint16_t crc = crc16Ccitt(payload);
  Serial.print(payload);
  Serial.print('*');
  if (crc < 0x1000) Serial.print('0');
  if (crc < 0x0100) Serial.print('0');
  if (crc < 0x0010) Serial.print('0');
  Serial.println(crc, HEX);
}
