const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 2 });

let cachedAccounts = [];

function escapeHtml(val) {
    return String(val ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function fmtMoney(val) {
    return inr.format(Number(val ?? 0));
}

function fmtTime(iso) {
    if (!iso) return '-';
    return iso.replace('T', ' ').slice(0, 19);
}

function showBanner(message, type = 'success') {
    const el = document.getElementById('bannerMsg');
    el.textContent = message;
    el.className = `banner ${type}`;
    setTimeout(() => el.classList.add('hidden'), 6000);
}

async function api(url, options = {}) {
    const res = await fetch(url, {
        headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
        ...options
    });
    const text = await res.text();
    const data = text ? JSON.parse(text) : null;
    if (!res.ok) {
        const msg = data?.detail || data?.message || `Request failed (${res.status})`;
        throw new Error(msg);
    }
    return data;
}

function badge(text, cls) {
    return `<span class="badge badge-${cls}">${escapeHtml(text)}</span>`;
}

async function loadDashboard() {
    const d = await api('/api/dashboard');
    document.getElementById('kpiBalance').textContent = fmtMoney(d.totalBalance);
    document.getElementById('kpiAccountsSub').textContent = `${d.activeAccounts} active / ${d.frozenAccounts} frozen`;
    document.getElementById('kpiOpenAlerts').textContent = d.openAlerts;
    document.getElementById('kpiHighAlertsSub').textContent = `${d.highSeverityOpenAlerts} HIGH severity open`;
    document.getElementById('kpiCriticalAccounts').textContent = d.criticalAccounts;
    document.getElementById('kpiTxns').textContent = d.totalTransactions;
    document.getElementById('kpiFailureSub').textContent = `${d.failedTransactions} failed (${d.failureRatePct}%)`;

    const pillsEl = document.getElementById('ruleSummaryPills');
    pillsEl.innerHTML = d.alertsByRule.map(r =>
        `<span class="rule-pill">${badge(r.severity, r.severity.toLowerCase())} <strong>${escapeHtml(r.ruleName)}</strong>: ${r.count}</span>`
    ).join('');
}

async function loadAlerts() {
    const status = document.getElementById('filterAlertStatus').value;
    const severity = document.getElementById('filterAlertSeverity').value;
    const rule = document.getElementById('filterAlertRule').value;
    const params = new URLSearchParams();
    if (status) params.set('status', status);
    if (severity) params.set('severity', severity);
    if (rule) params.set('rule', rule);

    const alerts = await api(`/api/alerts?${params.toString()}`);
    const tbody = document.getElementById('alertsTableBody');
    if (!alerts.length) {
        tbody.innerHTML = '<tr><td colspan="10">No alerts match the current filters.</td></tr>';
        return;
    }

    tbody.innerHTML = alerts.map(a => `
        <tr>
            <td>#${a.alertId}</td>
            <td><code>${escapeHtml(a.ruleName)}</code></td>
            <td>${badge(a.severity, a.severity.toLowerCase())}</td>
            <td>${badge(a.reviewStatus, a.reviewStatus.toLowerCase())}</td>
            <td>${escapeHtml(a.fullName)} (#${a.accountId})</td>
            <td>${escapeHtml(a.txnType)} / ${escapeHtml(a.channel)}</td>
            <td><strong>${fmtMoney(a.amount)}</strong></td>
            <td>${escapeHtml(a.city)}</td>
            <td>${fmtTime(a.txnTime)}</td>
            <td class="action-group">
                ${a.reviewStatus !== 'REVIEWED' ? `<button class="btn btn-xs btn-ghost" onclick="setAlertStatus(${a.alertId}, 'REVIEWED')">Review</button>` : ''}
                ${a.reviewStatus !== 'CLOSED' ? `<button class="btn btn-xs btn-success" onclick="setAlertStatus(${a.alertId}, 'CLOSED')">Close</button>` : ''}
                <button class="btn btn-xs btn-danger" onclick="setAccountStatus(${a.accountId}, 'FROZEN')">Freeze Acct</button>
            </td>
        </tr>
    `).join('');
}

async function loadAccountsAndDormancy() {
    const [accounts, dormant] = await Promise.all([
        api('/api/accounts'),
        api('/api/analytics/dormant-accounts?days=90')
    ]);
    cachedAccounts = accounts;
    populateAccountSelectors(accounts);

    const tbody = document.getElementById('accountsTableBody');
    tbody.innerHTML = accounts.map(a => {
        const riskCls = a.riskScore >= 10 ? 'critical' : (a.riskScore >= 5 ? 'watchlist' : 'normal');
        const nextStatus = a.status === 'FROZEN' ? 'ACTIVE' : 'FROZEN';
        const btnLabel = a.status === 'FROZEN' ? 'Unfreeze' : 'Freeze';
        return `
            <tr>
                <td>#${a.accountId}</td>
                <td>${escapeHtml(a.fullName)}</td>
                <td>${escapeHtml(a.branchName)}</td>
                <td>${escapeHtml(a.accountType)}</td>
                <td>${badge(a.kycStatus, a.kycStatus.toLowerCase())}</td>
                <td>${badge(a.status, a.status.toLowerCase())}</td>
                <td><strong>${fmtMoney(a.balance)}</strong></td>
                <td>${a.totalAlerts}</td>
                <td><strong>${a.riskScore}</strong></td>
                <td>${badge(a.riskLevel, riskCls)}</td>
                <td>
                    <button class="btn btn-xs ${a.status === 'FROZEN' ? 'btn-success' : 'btn-danger'}"
                            onclick="setAccountStatus(${a.accountId}, '${nextStatus}')">${btnLabel}</button>
                </td>
            </tr>
        `;
    }).join('');

    const dBody = document.getElementById('dormantTableBody');
    dBody.innerHTML = dormant.length ? dormant.map(d => `
        <tr>
            <td>#${d.accountId}</td>
            <td>${escapeHtml(d.fullName)}</td>
            <td>${fmtMoney(d.balance)}</td>
            <td>${fmtTime(d.lastTxn)}</td>
            <td><strong>${d.daysInactive} days</strong></td>
        </tr>
    `).join('') : '<tr><td colspan="5">No dormant accounts above 90 days.</td></tr>';
}

function populateAccountSelectors(accounts) {
    const opts = accounts.map(a =>
        `<option value="${a.accountId}">#${a.accountId} - ${escapeHtml(a.fullName)} (${a.accountType}, ${fmtMoney(a.balance)})</option>`
    ).join('');

    ['txFromAccount', 'txToAccount', 'singleAccount', 'ledgerAccountSelect'].forEach(id => {
        const el = document.getElementById(id);
        const prev = el.value;
        el.innerHTML = opts;
        if (prev) el.value = prev;
    });

    if (!document.getElementById('txToAccount').dataset.init) {
        document.getElementById('txFromAccount').value = '1';
        document.getElementById('txToAccount').value = '3';
        document.getElementById('txToAccount').dataset.init = '1';
    }

    const filterEl = document.getElementById('txnFilterAccount');
    const prevFilter = filterEl.value;
    filterEl.innerHTML = '<option value="">All Accounts</option>' + opts;
    if (prevFilter) filterEl.value = prevFilter;
}

async function loadAnalytics() {
    const [branches, topCust, cashflow, channels, peakHours] = await Promise.all([
        api('/api/branches'),
        api('/api/analytics/top-customers?limit=3'),
        api('/api/analytics/monthly-cashflow'),
        api('/api/analytics/channel-failures'),
        api('/api/analytics/peak-hours')
    ]);

    document.getElementById('branchTableBody').innerHTML = branches.map(b => `
        <tr>
            <td>${escapeHtml(b.branchName)}</td>
            <td>${escapeHtml(b.city)}</td>
            <td>${b.activeAccounts}</td>
            <td><strong>${fmtMoney(b.totalBalance)}</strong></td>
        </tr>
    `).join('');

    document.getElementById('topCustomersTableBody').innerHTML = topCust.map(c => `
        <tr>
            <td><strong>#${c.rank}</strong></td>
            <td>${escapeHtml(c.fullName)}</td>
            <td>${escapeHtml(c.city)}</td>
            <td>${badge(c.kycStatus, c.kycStatus.toLowerCase())}</td>
            <td><strong>${fmtMoney(c.totalBalance)}</strong></td>
        </tr>
    `).join('');

    document.getElementById('cashflowTableBody').innerHTML = cashflow.map(m => `
        <tr>
            <td>${escapeHtml(m.month)}</td>
            <td>${m.txnCount}</td>
            <td>${fmtMoney(m.inflow)}</td>
            <td>${fmtMoney(m.outflow)}</td>
            <td><strong>${fmtMoney(m.netFlow)}</strong></td>
        </tr>
    `).join('');

    document.getElementById('channelFailureTableBody').innerHTML = channels.map(ch => `
        <tr>
            <td><strong>${escapeHtml(ch.channel)}</strong></td>
            <td>${ch.totalTxns}</td>
            <td>${ch.failedTxns}</td>
            <td>${ch.failurePct.toFixed(2)}%</td>
        </tr>
    `).join('');

    document.getElementById('peakHoursTableBody').innerHTML = peakHours.map(h => `
        <tr>
            <td>${String(h.hourOfDay).padStart(2, '0')}:00</td>
            <td>${h.txnCount}</td>
            <td>${fmtMoney(h.totalAmount)}</td>
        </tr>
    `).join('');

    await loadLedger();
}

async function loadLedger() {
    const accountId = document.getElementById('ledgerAccountSelect').value || 1;
    const rows = await api(`/api/accounts/${accountId}/ledger`);
    document.getElementById('ledgerTableBody').innerHTML = rows.length ? rows.map(r => `
        <tr>
            <td>#${r.txnId}</td>
            <td>${fmtTime(r.txnTime)}</td>
            <td>${escapeHtml(r.txnType)}</td>
            <td>${fmtMoney(r.amount)}</td>
            <td>${escapeHtml(r.channel)}</td>
            <td><strong>${fmtMoney(r.runningNet)}</strong></td>
        </tr>
    `).join('') : '<tr><td colspan="6">No successful transactions yet.</td></tr>';
}

async function loadTransactionsAndAudit() {
    const acctId = document.getElementById('txnFilterAccount').value;
    const txnUrl = acctId ? `/api/transactions?accountId=${acctId}` : '/api/transactions';
    const [txns, audits] = await Promise.all([api(txnUrl), api('/api/audit')]);

    document.getElementById('transactionsTableBody').innerHTML = txns.map(t => `
        <tr>
            <td>#${t.txnId}</td>
            <td>#${t.accountId} (${escapeHtml(t.fullName)})</td>
            <td>${escapeHtml(t.txnType)}</td>
            <td>${fmtMoney(t.amount)}</td>
            <td>${escapeHtml(t.channel)}</td>
            <td>${escapeHtml(t.city)}</td>
            <td>${badge(t.status, t.status.toLowerCase())}</td>
            <td>${fmtTime(t.txnTime)}</td>
        </tr>
    `).join('');

    document.getElementById('auditTableBody').innerHTML = audits.length ? audits.map(a => `
        <tr>
            <td>#${a.auditId}</td>
            <td>#${a.accountId}</td>
            <td>${fmtMoney(a.oldBalance)}</td>
            <td><strong>${fmtMoney(a.newBalance)}</strong></td>
            <td>${fmtTime(a.changedAt)}</td>
        </tr>
    `).join('') : '<tr><td colspan="5">Execute a transfer or transaction to generate balance_audit rows.</td></tr>';
}

async function refreshAll() {
    await loadDashboard();
    await loadAccountsAndDormancy();
    await Promise.all([loadAlerts(), loadAnalytics(), loadTransactionsAndAudit()]);
}

window.setAlertStatus = async function(alertId, reviewStatus) {
    try {
        await api(`/api/alerts/${alertId}/status`, {
            method: 'PATCH',
            body: JSON.stringify({ reviewStatus })
        });
        showBanner(`Alert #${alertId} marked as ${reviewStatus}.`);
        await refreshAll();
    } catch (err) {
        showBanner(err.message, 'error');
    }
};

window.setAccountStatus = async function(accountId, status) {
    try {
        await api(`/api/accounts/${accountId}/status`, {
            method: 'PATCH',
            body: JSON.stringify({ status })
        });
        showBanner(`Account #${accountId} status changed to ${status}.`);
        await refreshAll();
    } catch (err) {
        showBanner(err.message, 'error');
    }
};

document.querySelectorAll('.tab-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        document.querySelectorAll('.tab-btn').forEach(b => b.classList.remove('active'));
        document.querySelectorAll('.tab-panel').forEach(p => p.classList.remove('active'));
        btn.classList.add('active');
        document.getElementById(`tab-${btn.dataset.tab}`).classList.add('active');
    });
});

document.getElementById('runRulesBtn').addEventListener('click', async () => {
    try {
        const res = await api('/api/fraud/run-rules', { method: 'POST' });
        showBanner(`Fraud engine completed: ${res.newAlertsCreated} new alert(s), ${res.totalAlertsNow} total alert(s).`);
        await refreshAll();
    } catch (err) {
        showBanner(err.message, 'error');
    }
});

['filterAlertStatus', 'filterAlertSeverity', 'filterAlertRule'].forEach(id => {
    document.getElementById(id).addEventListener('change', () => loadAlerts().catch(e => showBanner(e.message, 'error')));
});
document.getElementById('ledgerAccountSelect').addEventListener('change', () => loadLedger().catch(e => showBanner(e.message, 'error')));
document.getElementById('txnFilterAccount').addEventListener('change', () => loadTransactionsAndAudit().catch(e => showBanner(e.message, 'error')));

document.getElementById('transferForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const box = document.getElementById('transferResultBox');
    try {
        const res = await api('/api/transfers', {
            method: 'POST',
            body: JSON.stringify({
                fromAccountId: Number(document.getElementById('txFromAccount').value),
                toAccountId: Number(document.getElementById('txToAccount').value),
                amount: Number(document.getElementById('txAmount').value),
                channel: document.getElementById('txChannel').value,
                city: document.getElementById('txCity').value
            })
        });
        box.classList.remove('hidden');
        box.innerHTML = `<strong>Result:</strong> ${escapeHtml(res.result)}<br>
            Sender Balance After: <strong>${fmtMoney(res.fromBalanceAfter)}</strong> &bull;
            New Fraud Alerts Triggered: <strong>${res.alertsTriggered}</strong>`;
        showBanner(`Transfer #${res.fromAccountId} -> #${res.toAccountId}: ${res.result}`,
            res.result.startsWith('FAILED') ? 'error' : 'success');
        await refreshAll();
    } catch (err) {
        box.classList.remove('hidden');
        box.textContent = `Error: ${err.message}`;
        showBanner(err.message, 'error');
    }
});

document.getElementById('singleTxnForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    const box = document.getElementById('singleTxnResultBox');
    const rawTime = document.getElementById('singleTime').value;
    try {
        const res = await api('/api/transactions', {
            method: 'POST',
            body: JSON.stringify({
                accountId: Number(document.getElementById('singleAccount').value),
                txnType: document.getElementById('singleType').value,
                amount: Number(document.getElementById('singleAmount').value),
                channel: document.getElementById('singleChannel').value,
                city: document.getElementById('singleCity').value,
                txnTime: rawTime ? `${rawTime}:00` : null
            })
        });
        box.classList.remove('hidden');
        box.innerHTML = `<strong>Result:</strong> ${escapeHtml(res.result)} (Txn #${res.txnId})<br>
            Balance After: <strong>${fmtMoney(res.balanceAfter)}</strong> &bull;
            New Fraud Alerts Triggered: <strong>${res.alertsTriggered}</strong>`;
        showBanner(`Transaction #${res.txnId}: ${res.result} (${res.alertsTriggered} new alert(s))`,
            res.result.startsWith('FAILED') ? 'error' : 'success');
        await refreshAll();
    } catch (err) {
        box.classList.remove('hidden');
        box.textContent = `Error: ${err.message}`;
        showBanner(err.message, 'error');
    }
});

document.querySelectorAll('[data-preset]').forEach(btn => {
    btn.addEventListener('click', () => {
        const p = btn.dataset.preset;
        if (p === 'normal-transfer') {
            document.getElementById('txFromAccount').value = '1';
            document.getElementById('txToAccount').value = '3';
            document.getElementById('txAmount').value = '20000';
            document.getElementById('txChannel').value = 'UPI';
            document.getElementById('txCity').value = 'Hyderabad';
        } else if (p === 'insufficient-transfer') {
            document.getElementById('txFromAccount').value = '8';
            document.getElementById('txToAccount').value = '1';
            document.getElementById('txAmount').value = '999999';
            document.getElementById('txChannel').value = 'UPI';
            document.getElementById('txCity').value = 'Mumbai';
        } else if (p === 'highvalue-transfer') {
            document.getElementById('txFromAccount').value = '4';
            document.getElementById('txToAccount').value = '1';
            document.getElementById('txAmount').value = '250000';
            document.getElementById('txChannel').value = 'NETBANKING';
            document.getElementById('txCity').value = 'Chennai';
        } else if (p === 'midnight-txn') {
            document.getElementById('singleAccount').value = '4';
            document.getElementById('singleType').value = 'WITHDRAWAL';
            document.getElementById('singleAmount').value = '75000';
            document.getElementById('singleChannel').value = 'ATM';
            document.getElementById('singleCity').value = 'Chennai';
            document.getElementById('singleTime').value = '2026-11-26T02:15';
        } else if (p === 'kyc-txn') {
            document.getElementById('singleAccount').value = '6';
            document.getElementById('singleType').value = 'DEPOSIT';
            document.getElementById('singleAmount').value = '120000';
            document.getElementById('singleChannel').value = 'BRANCH';
            document.getElementById('singleCity').value = 'Mumbai';
            document.getElementById('singleTime').value = '';
        } else if (p === 'travel-txn') {
            document.getElementById('singleAccount').value = '9';
            document.getElementById('singleType').value = 'WITHDRAWAL';
            document.getElementById('singleAmount').value = '15000';
            document.getElementById('singleChannel').value = 'ATM';
            document.getElementById('singleCity').value = 'Delhi';
            document.getElementById('singleTime').value = '2026-11-25T11:05';
        }
    });
});

refreshAll().catch(err => showBanner(err.message, 'error'));
