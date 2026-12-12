import { useEffect, useState } from 'react';

type AlgorithmType = 'TOKEN_BUCKET' | 'SLIDING_WINDOW';
interface RateLimitRule {
  id: number; name: string; pathPattern: string; httpMethod: string; capacity: number;
  refillTokensPerSecond: number; windowSeconds: number; algorithm: AlgorithmType; enabled: boolean;
}
interface ProbeResult {
  index: number; status: number; limit: string | null; remaining: string | null;
  backend: string | null; algorithm: string | null; retryAfter: string | null; latencyMs: number;
}
const API_BASE = import.meta.env.VITE_API_BASE || '';

export default function App() {
  const [rules, setRules] = useState<RateLimitRule[]>([]);
  const [clientId, setClientId] = useState('client-alpha');
  const [burstSize, setBurstSize] = useState(8);
  const [results, setResults] = useState<ProbeResult[]>([]);
  const [summary, setSummary] = useState({ totalEvaluations: 0, allowed: 0, blocked: 0, redisEnabled: false });
  const [name, setName] = useState('custom-api-limit');
  const [capacity, setCapacity] = useState(5);
  const [refill, setRefill] = useState(1);
  const [algorithm, setAlgorithm] = useState<AlgorithmType>('TOKEN_BUCKET');
  const [adminUsername, setAdminUsername] = useState('');
  const [adminPassword, setAdminPassword] = useState('');
  const [adminMessage, setAdminMessage] = useState('Admin sign-in is required to manage rules and view operational metrics.');

  const authorization = () => adminUsername && adminPassword
    ? `Basic ${btoa(`${adminUsername}:${adminPassword}`)}` : '';
  const adminHeaders = (extra: Record<string, string> = {}) => ({
    ...extra,
    ...(authorization() ? { Authorization: authorization() } : {})
  });

  async function refresh() {
    if (!authorization()) {
      setAdminMessage('Enter the administrator credentials configured in your .env file.');
      return;
    }
    const [rulesRes, summaryRes] = await Promise.all([
      fetch(`${API_BASE}/api/v1/rules`, { headers: adminHeaders() }),
      fetch(`${API_BASE}/api/v1/metrics/summary`, { headers: adminHeaders() })
    ]);
    if (rulesRes.status === 401 || rulesRes.status === 403 || summaryRes.status === 401 || summaryRes.status === 403) {
      setAdminMessage('Authentication failed or this account is not authorized.');
      return;
    }
    if (rulesRes.ok) setRules(await rulesRes.json());
    if (summaryRes.ok) setSummary(await summaryRes.json());
    setAdminMessage(rulesRes.ok && summaryRes.ok ? 'Administrator access verified.' : 'Unable to load administrative data.');
  }

  useEffect(() => {
    if (adminUsername && adminPassword) refresh().catch(() => setAdminMessage('Could not reach the backend.'));
  }, [adminUsername, adminPassword]);

  async function fireBurst() {
    const out: ProbeResult[] = [];
    for (let i = 1; i <= Math.min(50, Math.max(1, burstSize)); i++) {
      const start = performance.now();
      const res = await fetch(`${API_BASE}/api/v1/demo/resource`, { headers: { 'X-Client-Id': clientId } });
      const latencyMs = Math.round(performance.now() - start);
      out.push({
        index: i, status: res.status, limit: res.headers.get('X-RateLimit-Limit'),
        remaining: res.headers.get('X-RateLimit-Remaining'), backend: res.headers.get('X-RateLimit-Backend'),
        algorithm: res.headers.get('X-RateLimit-Algorithm'), retryAfter: res.headers.get('Retry-After'), latencyMs
      });
    }
    setResults(out);
    await refresh();
  }

  async function createRule(e: React.FormEvent) {
    e.preventDefault();
    if (!authorization()) { setAdminMessage('Sign in as administrator before changing rules.'); return; }
    const res = await fetch(`${API_BASE}/api/v1/rules`, {
      method: 'POST', headers: adminHeaders({ 'Content-Type': 'application/json' }),
      body: JSON.stringify({
        name, pathPattern: '/api/v1/demo/**', httpMethod: 'GET', capacity,
        refillTokensPerSecond: refill, windowSeconds: 10, algorithm, enabled: true
      })
    });
    if (res.ok) { setName(`rule-${Date.now().toString().slice(-4)}`); await refresh(); }
    else setAdminMessage(`Rule creation failed (HTTP ${res.status}).`);
  }

  async function toggleRule(id: number) {
    const res = await fetch(`${API_BASE}/api/v1/rules/${id}/toggle`, {
      method: 'PATCH', headers: adminHeaders()
    });
    if (res.ok) await refresh();
    else setAdminMessage(`Rule update failed (HTTP ${res.status}).`);
  }

  return (
    <div className="container">
      <div className="header">
        <div>
          <h1 style={{ margin: 0 }}>Distributed Rate Limiter Gateway</h1>
          <p style={{ margin: '4px 0 0', color: '#475569' }}>
            Redis Lua Token Bucket &amp; Sliding Window with bounded in-memory failover
          </p>
        </div>
        <div style={{ display: 'flex', gap: 12, fontSize: 13 }}>
          <div className="card" style={{ padding: '10px 14px' }}>Evaluations: <strong>{summary.totalEvaluations}</strong></div>
          <div className="card" style={{ padding: '10px 14px' }}>Allowed: <strong>{summary.allowed}</strong></div>
          <div className="card" style={{ padding: '10px 14px' }}>Throttled: <strong>{summary.blocked}</strong></div>
        </div>
      </div>

      <div className="grid">
        <div className="card">
          <h2 style={{ marginTop: 0 }}>Administrator Access</h2>
          <label>Username</label>
          <input className="input" autoComplete="username" value={adminUsername} onChange={e => setAdminUsername(e.target.value)} />
          <label>Password</label>
          <input className="input" type="password" autoComplete="current-password" value={adminPassword} onChange={e => setAdminPassword(e.target.value)} />
          <button className="btn" onClick={() => refresh().catch(() => setAdminMessage('Could not reach the backend.'))}>Sign in / Refresh admin data</button>
          <p role="status" aria-live="polite">{adminMessage}</p>
          <p style={{ fontSize: 12 }}>Credentials are held only in this page's memory and sent over the same-origin API. Use HTTPS outside local development.</p>
        </div>

        <div className="card">
          <h2 style={{ marginTop: 0 }}>Traffic Burst Simulator</h2>
          <label>Client Partition Key (X-Client-Id)</label>
          <input className="input" value={clientId} maxLength={128} onChange={e => setClientId(e.target.value)} />
          <p style={{ fontSize: 12 }}>Demo-only caller-controlled key; it is not an authenticated client identity.</p>
          <label>Burst Requests (1–50)</label>
          <input className="input" type="number" min={1} max={50} value={burstSize} onChange={e => setBurstSize(Number(e.target.value))} />
          <button className="btn" onClick={fireBurst}>Send Burst</button>
          {results.length > 0 && <table style={{ marginTop: 16 }}>
            <thead><tr><th>#</th><th>Status</th><th>Remaining</th><th>Backend</th><th>Latency</th></tr></thead>
            <tbody>{results.map(row => <tr key={row.index}>
              <td>{row.index}</td><td><span className={row.status === 200 ? 'badge-ok' : 'badge-block'}>{row.status}</span></td>
              <td>{row.remaining ?? '-'} / {row.limit ?? '-'}</td><td>{row.backend ?? '-'}</td><td>{row.latencyMs} ms</td>
            </tr>)}</tbody>
          </table>}
        </div>

        <div className="card">
          <h2 style={{ marginTop: 0 }}>Dynamic Rate Limit Rules</h2>
          <form onSubmit={createRule} style={{ marginBottom: 16 }}>
            <label>Rule Name</label>
            <input className="input" value={name} maxLength={100} onChange={e => setName(e.target.value)} required />
            <label>Algorithm</label>
            <select className="input" value={algorithm} onChange={e => setAlgorithm(e.target.value as AlgorithmType)}>
              <option value="TOKEN_BUCKET">TOKEN_BUCKET</option><option value="SLIDING_WINDOW">SLIDING_WINDOW</option>
            </select>
            <div style={{ display: 'flex', gap: 10 }}>
              <div style={{ flex: 1 }}><label>Capacity</label><input className="input" type="number" min={1} max={100000} value={capacity} onChange={e => setCapacity(Number(e.target.value))} /></div>
              <div style={{ flex: 1 }}><label>Refill / sec</label><input className="input" type="number" step="0.5" min={0.001} max={10000} value={refill} onChange={e => setRefill(Number(e.target.value))} /></div>
            </div>
            <button className="btn" type="submit">Add Rule</button>
          </form>
          <table><thead><tr><th>Rule</th><th>Algorithm</th><th>Cap</th><th>State</th></tr></thead>
            <tbody>{rules.map(rule => <tr key={rule.id}>
              <td>{rule.name}</td><td>{rule.algorithm}</td><td>{rule.capacity}</td>
              <td><button className="btn btn-secondary" onClick={() => toggleRule(rule.id)}>{rule.enabled ? 'Enabled' : 'Disabled'}</button></td>
            </tr>)}</tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
