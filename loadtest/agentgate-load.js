import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const TENANT_COUNT = 10;
const BUDGET_LIMIT = 500;
const ACTION_COST = 10;

const completedActions = new Counter('agentgate_completed');
const noBudgetActions = new Counter('agentgate_no_budget');
const failedActions = new Counter('agentgate_failed');
const rateLimited = new Counter('agentgate_rate_limited_429');

export const options = {
    scenarios: {
        agent_storm: {
            executor: 'ramping-vus',
            startVUs: 10,
            stages: [
                { duration: '5s', target: 50 },
                { duration: '15s', target: 100 },
                { duration: '5s', target: 0 },
            ],
        },
    },
    thresholds: {
        http_req_duration: ['p(95)<2000'],
    },
};

function formPost(path, formBody) {
    return http.post(`${BASE_URL}${path}`, formBody, {
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    });
}

export function setup() {
    const runId = Date.now().toString().slice(-6);
    const tenants = [];

    for (let i = 0; i < TENANT_COUNT; i++) {
        const tenantId = `k6-${runId}-${i}`;

        const userRes = formPost(
            '/oauth2/token',
            `grant_type=password&username=alice&tenant_id=${tenantId}&scope=actions:write+policies:write+budgets:write+audit:read`
        );
        const adminToken = userRes.json('access_token');

        const actorRes = formPost(
            '/oauth2/token',
            `grant_type=client_credentials&client_id=load-bot&tenant_id=${tenantId}`
        );
        const actorToken = actorRes.json('access_token');

        const exRes = formPost(
            '/oauth2/token',
            `grant_type=urn:ietf:params:oauth:grant-type:token-exchange&subject_token=${adminToken}&actor_token=${actorToken}&scope=actions:write`
        );
        const botToken = exRes.json('access_token');

        const adminHeaders = {
            Authorization: `Bearer ${adminToken}`,
            'Content-Type': 'application/json',
        };

        http.post(
            `${BASE_URL}/policies`,
            JSON.stringify({ tenantId, agentId: 'load-bot', tool: 'send_email', effect: 'ALLOW' }),
            { headers: adminHeaders }
        );
        http.post(
            `${BASE_URL}/budgets`,
            JSON.stringify({ tenantId, totalLimit: BUDGET_LIMIT }),
            { headers: adminHeaders }
        );

        tenants.push({ tenantId, adminToken, botToken });
    }

    return { tenants };
}

export default function (data) {
    const t = data.tenants[(__VU - 1) % data.tenants.length];
    const res = http.post(
        `${BASE_URL}/actions`,
        JSON.stringify({
            tenantId: t.tenantId,
            agentId: 'load-bot',
            tool: 'send_email',
            estimatedCost: ACTION_COST,
            input: { simulate: 'NORMAL' },
        }),
        {
            headers: {
                Authorization: `Bearer ${t.botToken}`,
                'Content-Type': 'application/json',
            },
        }
    );

    if (res.status === 429) {
        rateLimited.add(1);
    } else if (res.status === 201) {
        const status = res.json('status');
        if (status === 'COMPLETED') completedActions.add(1);
        else if (status === 'NO_BUDGET') noBudgetActions.add(1);
        else if (status === 'FAILED') failedActions.add(1);
    }

    check(res, {
        'status is 201 or 429': (r) => r.status === 201 || r.status === 429,
    });

    sleep(0.05);
}

export function teardown(data) {
    // Wait for Kafka Outbox + consumers to finish settling
    sleep(3);

    let overspendCount = 0;
    let brokenAuditCount = 0;

    for (let i = 0; i < data.tenants.length; i++) {
        const t = data.tenants[i];
        const headers = { Authorization: `Bearer ${t.adminToken}` };

        const bRes = http.get(`${BASE_URL}/budgets/${t.tenantId}`, { headers });
        const b = bRes.json();
        const totalSpent = b.used + b.reserved;
        if (totalSpent > BUDGET_LIMIT) {
            overspendCount++;
            console.error(`OVERSPEND on ${t.tenantId}: used=${b.used}, reserved=${b.reserved}, limit=${BUDGET_LIMIT}`);
        }

        const aRes = http.get(`${BASE_URL}/audit/verify?tenantId=${t.tenantId}`, { headers });
        const a = aRes.json();
        if (!a.valid) {
            brokenAuditCount++;
            console.error(`BROKEN AUDIT on ${t.tenantId}: brokenAt=${a.brokenAt}`);
        }
    }

    console.log(`=== ZERO-OVERSPEND VERIFICATION ===`);
    console.log(`Tenants checked: ${data.tenants.length} | Overspend violations: ${overspendCount} | Broken audit chains: ${brokenAuditCount}`);
}