import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 25,
  duration: '15s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<250'],
  },
};

export function setup() {
  const res1 = http.post('http://localhost:8080/api/v1/accounts', JSON.stringify({
    ownerName: 'k6-Alice',
    currency: 'INR',
  }), { headers: { 'Content-Type': 'application/json' } });

  const res2 = http.post('http://localhost:8080/api/v1/accounts', JSON.stringify({
    ownerName: 'k6-Bob',
    currency: 'INR',
  }), { headers: { 'Content-Type': 'application/json' } });

  const aliceId = res1.json('id');
  const bobId = res2.json('id');

  http.post('http://localhost:8080/api/v1/transactions/deposit', JSON.stringify({
    accountId: aliceId,
    amount: 1000000.00,
    description: 'k6 seed',
  }), { headers: { 'Content-Type': 'application/json', 'Idempotency-Key': `k6-seed-${Date.now()}` } });

  return { aliceId, bobId };
}

export default function (data) {
  const key = `k6-${__VU}-${__ITER}-${Date.now()}`;
  const res = http.post('http://localhost:8080/api/v1/transactions/transfer', JSON.stringify({
    fromAccountId: data.aliceId,
    toAccountId: data.bobId,
    amount: 1.00,
    description: 'k6 load transfer',
  }), { headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key } });

  check(res, { 'status is 200': (r) => r.status === 200 });
}
