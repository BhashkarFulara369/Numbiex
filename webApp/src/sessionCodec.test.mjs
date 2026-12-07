import test from 'node:test';
import assert from 'node:assert/strict';
import { compareSessionsForWeb, decodeSessionForWeb, thresholdAlertsForWeb } from '../../sharedLogic/build/dist/js/productionLibrary/sharedLogic.mjs';

// Fixture writer only; production decoding and CRC validation run in sharedLogic's compiled Kotlin module.
const crc32 = (bytes) => {
  let crc = 0xffffffff;
  for (const byte of bytes) {
    crc ^= byte;
    for (let bit = 0; bit < 8; bit++) crc = crc & 1 ? (crc >>> 1) ^ 0xedb88320 : crc >>> 1;
  }
  return (crc ^ 0xffffffff) >>> 0;
};

const int = (value) => { const bytes = Buffer.alloc(4); bytes.writeInt32BE(value); return bytes; };
const long = (value) => { const bytes = Buffer.alloc(8); bytes.writeBigInt64BE(BigInt(value)); return bytes; };
const short = (value) => { const bytes = Buffer.alloc(2); bytes.writeUInt16BE(value); return bytes; };

function reading(sequence, timestampNanos, channels = [{ name: 'Voltage', unit: 'V', value: 3.25 }], temperature = 24, humidity = 45) {
  const fields = [Buffer.from([1]), long(sequence), long(timestampNanos), int(temperature), int(humidity)];
  if (channels !== null) {
    fields.push(short(channels.length));
    for (const channel of channels) {
      const name = Buffer.from(channel.name);
      const unit = Buffer.from(channel.unit);
      const value = Buffer.alloc(8); value.writeDoubleBE(channel.value);
      fields.push(short(name.length), name, short(unit.length), unit, value);
    }
  }
  return Buffer.concat(fields);
}

const gap = (firstMissingSequence, missingSampleCount, nextSequence, timestampNanos) => Buffer.concat([
  Buffer.from([2]), long(firstMissingSequence), int(missingSampleCount), long(nextSequence), long(timestampNanos),
]);

function recording({ version = 3, records, corruptChecksum = false } = {}) {
  const sessionRecords = records ?? [reading(7, 3_000_000_000)];
  const header = [
    Buffer.from(`NUMBIEX${version}`), Buffer.from([0, 1]), int(2_000), int(30), int(3), int(sessionRecords.length), short(0),
  ];
  if (version !== 1) header.push(short(0));
  const body = Buffer.concat([...header, ...sessionRecords.map((record) => version === 3 ? record : reading(
    record.sequence ?? 7,
    record.timestampNanos ?? 3_000_000_000,
    null,
    record.temperature ?? 24,
    record.humidity ?? 45,
  ))]);
  const checksum = corruptChecksum ? crc32(body) ^ 1 : crc32(body);
  return Buffer.concat([body, Buffer.from('END!'), int(sessionRecords.length), int(checksum | 0)]);
}

const base64 = (bytes) => bytes.toString('base64');

test('Kotlin codec maps legacy NUMBIEX1 and NUMBIEX2 fields to named channels', () => {
  for (const version of [1, 2]) {
    const session = decodeSessionForWeb(base64(recording({ version, records: [{ sequence: 7, timestampNanos: 3_000_000_000, temperature: 24, humidity: 45 }] })), 'Temperature');
    assert.equal(session.integrity, 'verified');
    assert.deepEqual(session.channels.map(({ name, unit }) => [name, unit]), [['Temperature', '°C'], ['Humidity', '%']]);
    assert.equal(session.samples[0].value, 24);
    assert.equal(session.samples[0].unit, '°C');
  }
});

test('Kotlin NUMBIEX3 facade returns typed arbitrary channels and fractional values', () => {
  const bytes = recording({ records: [reading(7, 3_000_000_000, [
    { name: 'Voltage', unit: 'V', value: 3.25 },
    { name: 'Board temperature', unit: '°C', value: 21.75 },
  ])] });
  const session = decodeSessionForWeb(base64(bytes), 'Voltage');
  assert.equal(session.integrity, 'verified');
  assert.deepEqual(session.channels.map(({ name }) => name), ['Voltage', 'Board temperature']);
  assert.equal(session.samples[0].value, 3.25);
  assert.equal(session.summary.first, 3.25);
});

test('Kotlin comparison preserves trigger indices, sequence gaps, summaries, and threshold rules', () => {
  const channels = (value) => [{ name: 'Voltage', unit: 'V', value }, { name: 'Current', unit: 'A', value: 0.4 }];
  const first = recording({ records: [reading(7, 3_000_000_000, channels(1.75)), gap(8, 1, 9, 5_000_000_000), reading(9, 5_000_000_000, channels(2.0))] });
  const second = recording({ records: [reading(7, 8_000_000_000, channels(3.0)), gap(8, 1, 9, 10_000_000_000), reading(9, 10_000_000_000, channels(3.25))] });
  const compared = compareSessionsForWeb(base64(first), base64(second), 'Voltage');
  assert.equal(compared.unit, 'V');
  assert.deepEqual(compared.first.map((point) => point.index), [0, 1]);
  assert.equal(compared.first[1].sequence, '9');
  assert.equal(compared.first[1].breakBefore, true);
  assert.equal(compared.firstSummary.change, 0.25);
  assert.equal(compared.secondSummary.change, 0.25);

  const alerts = thresholdAlertsForWeb(base64(second), 'Voltage', 3.25, 1, 'LESS_OR_EQUAL');
  assert.deepEqual(alerts.map((alert) => alert.index), [0, 1]);
  assert.equal(alerts[1].comparison, '≤');
});

test('Kotlin codec classifies checksum corruption and recovers truncated content', () => {
  assert.equal(decodeSessionForWeb(base64(recording({ corruptChecksum: true })), 'Voltage').integrity, 'corrupted');
  const truncated = recording().subarray(0, -5);
  const recovered = decodeSessionForWeb(base64(truncated), 'Voltage');
  assert.equal(recovered.integrity, 'recovered');
  assert.equal(recovered.complete, false);
  assert.equal(recovered.samples.length, 1);
});
