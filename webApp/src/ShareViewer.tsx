import { useEffect, useState } from 'react';
import { compareSessionsForWeb, decodeSessionForWeb } from '@numbiex/shared-logic';

type PublishedRun = { id: string; label: string; note: string; downloadUrl: string; expiresInSeconds: number };
type SharePayload = { experiment: { id: string; title: string; note: string }; runs: PublishedRun[]; downloadUrlsExpireInSeconds: number };
type Session = ReturnType<typeof decodeSessionForWeb>;
type Sample = Session['samples'][number];
type Channel = Session['channels'][number];
type SessionView = {
  sourceLabel: string;
  integrity: string;
  complete: boolean;
  warnings: string[];
  channels: Channel[];
  samples: Sample[];
  summary: Session['summary'];
};

const colors = ['#0D6E6B', '#2A57B8'];

function toBase64(buffer: ArrayBuffer) {
  const bytes = new Uint8Array(buffer);
  let binary = '';
  const chunkSize = 0x8000;
  for (let offset = 0; offset < bytes.length; offset += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(offset, offset + chunkSize));
  }
  return btoa(binary);
}

function decode(bytes: ArrayBuffer, channel: string): Session { return decodeSessionForWeb(toBase64(bytes), channel); }

function lines(samples: Sample[], min: number, max: number, maxTime: number) {
  const y = (value: number) => 250 - ((value - min) / (max - min || 1)) * 220;
  const x = (sample: Sample) => 30 + (sample.elapsedNanos / (maxTime || 1)) * 700;
  const paths: string[] = [];
  let active = '';
  for (const sample of samples) {
    if (sample.breakBefore && active) { paths.push(active); active = ''; }
    active += `${active ? ' L' : 'M'} ${x(sample).toFixed(1)} ${y(sample.value).toFixed(1)}`;
  }
  if (active) paths.push(active);
  return { paths, x, y };
}

export function ShareViewer() {
  const [payload, setPayload] = useState<SharePayload | null>(null);
  const [recordings, setRecordings] = useState<ArrayBuffer[]>([]);
  const [sessions, setSessions] = useState<SessionView[]>([]);
  const [channels, setChannels] = useState<Channel[]>([]);
  const [channel, setChannel] = useState('Temperature');
  const [selected, setSelected] = useState<{ run: number; sample: Sample } | null>(null);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const token = new URLSearchParams(location.search).get('share');
    const api = import.meta.env.VITE_NUMBIEX_SHARE_API as string | undefined;
    const anonKey = import.meta.env.VITE_NUMBIEX_SUPABASE_ANON_KEY as string | undefined;
    if (!token || !api) { setError('This share link is incomplete or the viewer is not configured.'); setLoading(false); return; }
    (async () => {
      try {
        const response = await fetch(api.replace(/\/$/, '') + '/view-share', {
          method: 'POST', headers: { 'content-type': 'application/json', ...(anonKey ? { apikey: anonKey } : {}) }, body: JSON.stringify({ token }),
        });
        const result = await response.json();
        if (!response.ok) throw new Error(result.error || 'Share is unavailable or revoked.');
        const bytes = await Promise.all((result.runs as PublishedRun[]).map(async (run) => {
          const file = await fetch(run.downloadUrl);
          if (!file.ok) throw new Error(`Could not download ${run.label}`);
          return file.arrayBuffer();
        }));
        const decoded = bytes.map((item) => decode(item, ''));
        const options = [...new Map(decoded.flatMap((session) => session.channels).map((entry) => [entry.name.toLowerCase(), entry] as const)).values()];
        setPayload(result); setRecordings(bytes); setChannels(options);
        if (options.length) setChannel(options[0].name);
      } catch (cause) { setError(cause instanceof Error ? cause.message : 'Could not open this share.'); }
      finally { setLoading(false); }
    })();
  }, []);

  useEffect(() => {
    if (recordings.length !== 2) return;
    try {
      const decoded = recordings.map((bytes) => decode(bytes, channel));
      const compared = compareSessionsForWeb(toBase64(recordings[0]), toBase64(recordings[1]), channel);
      setError('');
      setSessions(decoded.map((session, index) => ({
        sourceLabel: session.sourceLabel,
        integrity: session.integrity,
        complete: session.complete,
        warnings: [...session.warnings],
        channels: [...session.channels],
        samples: index === 0 ? [...compared.first] : [...compared.second],
        summary: index === 0 ? compared.firstSummary : compared.secondSummary,
      })));
      setSelected(null);
    } catch (cause) { setSessions([]); setError(cause instanceof Error ? cause.message : 'Could not analyze recordings.'); }
  }, [recordings, channel]);

  const selectedChannel = channels.find((entry) => entry.name === channel) ?? { name: channel, unit: '' };
  const channelLabel = `${selectedChannel.name}${selectedChannel.unit ? ` — ${selectedChannel.unit}` : ''}`;
  const values = sessions.flatMap((session) => session.samples.map((sample) => sample.value));
  const min = Math.min(...values, 0); const max = Math.max(...values, 1);
  const maxTime = Math.max(...sessions.flatMap((session) => session.samples.map((sample) => sample.elapsedNanos)), 1);
  const traces = sessions.map((session) => lines(session.samples, min, max, maxTime));

  return <main className="share-page">
    <header><div className="eyebrow">Shared experiment</div><h1>{payload?.experiment.title ?? 'Experiment share'}</h1>
      <p>{payload?.experiment.note || 'Compare the two saved recordings.'}</p></header>
    {loading && <section className="card">Opening private recordings…</section>}
    {error && <section className="card error">{error}</section>}
    {payload && sessions.length === 2 && <>
      <section className="toolbar card"><div><span className="eyebrow">Choose a signal</span><div className="channel-buttons">
        {channels.map((option) => <button key={option.name} className={channel === option.name ? 'active' : ''} onClick={() => setChannel(option.name)}>{option.name} — {option.unit}</button>)}
      </div></div><div className="expiry">Download links expire after {payload.downloadUrlsExpireInSeconds / 60} minutes. Reload this share to request new links.</div></section>
      <section className="card chart-card"><div className="legend">{payload.runs.map((run, i) => <span style={{ color: colors[i] }} key={run.id}>● {run.label}</span>)}</div>
        <svg viewBox="0 0 760 280" role="img" aria-label={`${channelLabel} comparison`}>
          {[0, 1, 2, 3, 4].map((n) => <line key={n} x1="30" x2="730" y1={30 + n * 55} y2={30 + n * 55} stroke="#E2DDD2" />)}
          {traces.map((trace, runIndex) => trace.paths.map((path, part) => <path key={`${runIndex}-${part}`} d={path} fill="none" stroke={colors[runIndex]} strokeWidth="3" strokeLinecap="round" strokeLinejoin="round" />))}
          {sessions.map((session, runIndex) => session.samples.map((sample) => <circle key={`${runIndex}-${sample.index}`} cx={traces[runIndex].x(sample)} cy={traces[runIndex].y(sample.value)} r="4" fill={colors[runIndex]} onClick={() => setSelected({ run: runIndex, sample })}>
            <title>{payload.runs[runIndex].label} — index {sample.index} — seq {sample.sequence} — {sample.value} {sample.unit} — {Number(sample.timestampNanos) / 1e6} ms</title>
          </circle>))}
        </svg>
        <div className="axis-label">Elapsed time from the first recorded sample in each run</div>
      </section>
      {selected && <section className="card selected">{payload.runs[selected.run].label} — sample {selected.sample.index} — sequence {selected.sample.sequence} — {selected.sample.value} {selected.sample.unit} — original timestamp {Number(selected.sample.timestampNanos) / 1e6} ms</section>}
      <section className="run-grid">{payload.runs.map((run, i) => {
        const samples = sessions[i].samples;
        const summary = sessions[i].summary;
        return <article className="card run-card" key={run.id}><div className="eyebrow" style={{ color: colors[i] }}>{run.label}</div>
          <p>{run.note || `${samples.length} readings — ${sessions[i].integrity}`}</p>
          {summary ? <div className="summary"><span>First <b>{summary.first} {samples[0]?.unit}</b></span><span>Last <b>{summary.last} {samples[samples.length - 1]?.unit}</b></span><span>Change <b>{summary.change > 0 ? '+' : ''}{summary.change} {samples[0]?.unit}</b></span></div> : <p>No valid readings for this channel.</p>}
          <p className="integrity">{sessions[i].integrity}{sessions[i].complete ? '' : ' — incomplete'} — {samples.length} valid readings — gaps break the plotted line</p>
          {sessions[i].warnings.map((warning) => <p className="integrity" key={warning}>{warning}</p>)}
          <a className="download" href={run.downloadUrl} download>{`Download ${run.label} .nmbx`}</a>
          <details><summary>Reading details</summary><div className="samples">{samples.map((sample) => <button key={sample.index} onClick={() => setSelected({ run: i, sample })}>#{sample.index} — seq {sample.sequence} — {Number(sample.timestampNanos) / 1e6} ms — {sample.value} {sample.unit}</button>)}</div></details>
        </article>;
      })}</section>
      <footer>Already-issued download URLs can remain usable until their expiry, even after a share is revoked.</footer>
    </>}
  </main>;
}
