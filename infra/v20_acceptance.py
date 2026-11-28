#!/usr/bin/env python3
"""V20 — E2E HTTP và load test an toàn trên stack demo local. Không gọi VNPay thật."""
import argparse
import concurrent.futures
import datetime as dt
import hashlib
import hmac
import json
import math
import os
import threading
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

BASE = 'http://127.0.0.1:5173'
TEST_MERCHANT = 'V20TEST1'
TEST_SECRET = 'v20-local-fixture-only-not-a-real-merchant'

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())

def call(method, path, token=None, body=None, headers=None):
    if not path.startswith('/api/v1/') and not path.startswith('/internal/') and not path.startswith('/actuator'):
        raise ValueError('Path không hợp lệ')
    h = {'Accept': 'application/json'}
    if token: h['Authorization'] = 'Bearer ' + token
    if body is not None: h['Content-Type'] = 'application/json'
    h.update(headers or {})
    req = urllib.request.Request(BASE + path, data=None if body is None else json.dumps(body).encode(), headers=h, method=method)
    try:
        with OPENER.open(req, timeout=15) as r: return r.status, r.headers, r.read()
    except urllib.error.HTTPError as e: return e.code, e.headers, e.read()

def expect(method, path, token=None, body=None, status=200, headers=None):
    code, response_headers, raw = call(method, path, token, body, headers)
    if code != status: raise AssertionError(f'{method} {path.split("?")[0]}: expected {status}, got {code}')
    return response_headers, json.loads(raw) if raw and 'json' in response_headers.get('Content-Type','') else raw

def signed_ipn(ref, amount):
    fields = dict(vnp_TmnCode=TEST_MERCHANT, vnp_TxnRef=ref, vnp_Amount=str(amount*100), vnp_ResponseCode='00', vnp_TransactionStatus='00', vnp_TransactionNo='123456789')
    canonical = urllib.parse.urlencode(sorted(fields.items()))
    fields['vnp_SecureHash'] = hmac.new(TEST_SECRET.encode(), canonical.encode(), hashlib.sha512).hexdigest()
    return fields

def register():
    return expect('POST','/api/v1/auth/register',body={'email':f'v20-{uuid.uuid4().hex}@example.com','password':'local-fixture-123'},status=201)[1]['accessToken']

def e2e(synthetic, cors_origin):
    admin = expect('POST','/api/v1/auth/login',body={'email':os.environ['V20_ADMIN_EMAIL'],'password':os.environ['V20_ADMIN_PASSWORD']})[1]['accessToken']
    buyer, other = register(), register()
    expect('GET','/api/v1/auth/me', status=401)
    expect('GET','/api/v1/auth/me','invalid-token',status=401)
    expect('GET','/api/v1/payments/admin/pending',buyer,status=403)
    expect('GET','/api/v1/payments/admin/pending',admin)
    expect('GET','/internal/v1/notification/email/no-token',status=404)
    expect('GET','/actuator/health',status=404)
    config=expect('GET','/api/v1/auth/config')[1]
    assert set(config)=={'googleClientId'}, 'Public config không được chứa secret'
    headers={'Origin':cors_origin,'Access-Control-Request-Method':'GET','Access-Control-Request-Headers':'Authorization'}
    cors_headers,_=expect('OPTIONS','/api/v1/auth/me',headers=headers)
    assert cors_headers.get('Access-Control-Allow-Origin')==cors_origin
    headers['Origin']='https://untrusted.invalid'
    bad, rh, _=call('OPTIONS','/api/v1/auth/me',headers=headers)
    assert bad==403 and not rh.get('Access-Control-Allow-Origin'), 'CORS phải từ chối origin lạ'
    collections=expect('GET','/api/v1/collections')[1]; assert collections, 'Cần seed collection demo'
    slug='v20-'+uuid.uuid4().hex
    product=expect('POST','/api/v1/admin/products',admin,{'slug':slug,'name':'V20 TEST ONLY','description':'Synthetic local fixture','price':100000,'collectionSlug':collections[0]['slug'],'editionSize':1},201)[1]['id']
    expect('POST',f'/api/v1/admin/inventory/{product}/initialize',admin,{'onHand':1})
    now=dt.datetime.now(dt.timezone.utc)
    expect('POST','/api/v1/admin/drops',admin,{'slug':slug,'name':'V20 synthetic drop','productId':product,'description':'Test only','editionSize':1,'perAccountLimit':1,'opensAt':(now-dt.timedelta(minutes=1)).isoformat(),'closesAt':(now+dt.timedelta(hours=1)).isoformat()},201)
    batch='/api/v1/inventory/batch?'+urllib.parse.urlencode({'ids':product})
    assert expect('GET',batch)[1][0]['available']==1
    for token in (buyer,other): expect('POST','/api/v1/cart/items',token,{'productId':product,'quantity':1})
    gate=threading.Barrier(2)
    def checkout(token):
        gate.wait(timeout=10)
        code, _, raw=call('POST','/api/v1/orders/checkout',token)
        return code,token,json.loads(raw) if code==201 else None
    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        f1,f2=pool.submit(checkout,buyer),pool.submit(checkout,other)
        results=[f1.result(),f2.result()]
    assert sorted(r[0] for r in results)==[201,409], 'Chỉ một khách được giữ sản phẩm cuối'
    winner=next(r for r in results if r[0]==201); loser=next(r[1] for r in results if r[0]==409)
    token,order=winner[1],winner[2]['orderId']
    assert expect('GET',batch)[1][0]['available']==0
    expect('GET',f'/api/v1/orders/{order}',loser,status=404)
    expect('POST',f'/api/v1/orders/{order}/confirm',token,status=403)
    if synthetic:
        # Cấu hình test-only riêng trên stack CI. Không mở paymentUrl, không gửi tiền.
        start=expect('POST',f'/api/v1/payments/vnpay/orders/{order}',token)[1]
        url=urllib.parse.urlsplit(start['paymentUrl']); fields=dict(urllib.parse.parse_qsl(url.query))
        assert fields['vnp_TmnCode']==TEST_MERCHANT, 'Không mô phỏng IPN trên Merchant thật!'
        ref=start['txnRef']; query=signed_ipn(ref,100000)
        expect('GET',f'/api/v1/payments/references/{ref}',loser,status=404)
        _, _=expect('GET','/api/v1/payments/vnpay/return?'+urllib.parse.urlencode(query),status=302)
        assert expect('GET',f'/api/v1/payments/references/{ref}',token)[1]['status']=='PENDING'
        tampered=dict(query,vnp_Amount='1')
        assert expect('GET','/api/v1/payments/vnpay/ipn?'+urllib.parse.urlencode(tampered))[1]['RspCode']=='97'
        ipn='/api/v1/payments/vnpay/ipn?'+urllib.parse.urlencode(query)
        assert expect('GET',ipn)[1]['RspCode']=='00'
        assert expect('GET',ipn)[1]['RspCode']=='02'
        assert expect('GET',f'/api/v1/payments/references/{ref}',token)[1]['status']=='SUCCEEDED'
    else:
        # Không dùng thông tin Sandbox thật. Test thanh toán qua merchant confirm có sẵn.
        expect('POST',f'/api/v1/orders/{order}/confirm',admin)
    assert expect('GET',batch)[1][0]['onHand']==0
    certs=expect('GET','/api/v1/me/certificates',token)[1]
    cert=[c for c in certs if c['orderId']==order]; assert len(cert)==1
    path='/api/v1/me/certificates/'+cert[0]['token']+'/pdf'
    expect('GET',path,loser,status=404)
    pdf=expect('GET',path,token)[1]; assert isinstance(pdf,bytes) and pdf.startswith(b'%PDF')
    print('PASS: checkout race, stock, RBAC, ownership, CORS, certificate/PDF, '+('synthetic IPN' if synthetic else 'admin confirmation'))

def percentile(values, q):
    if not values: raise ValueError('Không có mẫu')
    return sorted(values)[max(0,math.ceil(len(values)*q)-1)]

def load(count, workers, p95_limit):
    paths=['/api/v1/health','/api/v1/products?size=12','/api/v1/drops']
    products=expect('GET','/api/v1/products?size=12')[1]['items']
    if products: paths.append('/api/v1/inventory/batch?'+urllib.parse.urlencode([('ids',p['id']) for p in products]))
    def one(i):
        start=time.perf_counter()
        try: code,_,_=call('GET',paths[i%len(paths)])
        except Exception: code=0
        return code,(time.perf_counter()-start)*1000
    start=time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool: rows=list(pool.map(one,range(count)))
    elapsed=time.perf_counter()-start
    lat=[v for _,v in rows]; errors=sum(code!=200 for code,_ in rows)
    result={'requests':count,'workers':workers,'errors':errors,'requestsPerSecond':round(count/elapsed,2),'p50Ms':round(percentile(lat,.5),2),'p95Ms':round(percentile(lat,.95),2),'maxMs':round(max(lat),2)}
    print(json.dumps(result,ensure_ascii=False)); assert errors==0 and result['p95Ms']<=p95_limit,'Load gate failed'

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode',choices=['e2e','load']); parser.add_argument('--local-only',action='store_true')
    parser.add_argument('--synthetic-vnpay',action='store_true'); parser.add_argument('--cors-origin',default='http://localhost:5173')
    parser.add_argument('--requests',type=int,default=120); parser.add_argument('--workers',type=int,default=4); parser.add_argument('--p95-ms',type=int,default=1000)
    args=parser.parse_args()
    if not args.local_only or not 1<=args.requests<=2000 or not 1<=args.workers<=10 or args.p95_ms<=0: parser.error('Chỉ local demo; 1-2000 requests, tối đa 10 worker')
    if args.mode=='e2e':
        if args.synthetic_vnpay and os.getenv('V20_SYNTHETIC_FIXTURE')!='yes': parser.error('Synthetic IPN chỉ dùng stack test riêng với V20_SYNTHETIC_FIXTURE=yes')
        if args.synthetic_vnpay:
            # Xác nhận container dùng đúng cả Merchant và secret test trước khi tạo dữ liệu.
            check = subprocess.run(['docker','exec','relic-backend','sh','-c',
                'test "$VNPAY_TMN_CODE" = V20TEST1 && test "$VNPAY_HASH_SECRET" = v20-local-fixture-only-not-a-real-merchant && test "${VNPAY_RECONCILE_ENABLED:-false}" = false'], capture_output=True)
            if check.returncode: parser.error('Container không phải Merchant fixture V20; không chạy synthetic IPN')
        e2e(args.synthetic_vnpay,args.cors_origin)
    else: load(args.requests,args.workers,args.p95_ms)
if __name__=='__main__': main()
