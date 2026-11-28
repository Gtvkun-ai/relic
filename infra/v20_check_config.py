#!/usr/bin/env python3
"""Kiểm tra cấu hình container thực tế; không in secret. Chỉ dùng local Docker."""
import argparse
import json
import re
import subprocess
from urllib.parse import urlsplit

SANDBOX='https://sandbox.vnpayment.vn/paymentv2/vpcpay.html'
DEV_JWT='relic-dev-only-hs256-secret-change-this-before-deploy-2026'

def evaluate(env, origin):
    checks={}
    checks['VNPay merchant code (8 ký tự)']=bool(re.fullmatch('[A-Za-z0-9]{8}',env.get('VNPAY_TMN_CODE','')))
    checks['VNPay hash secret đã nạp']=bool(env.get('VNPAY_HASH_SECRET','').strip())
    checks['VNPay URL sandbox đúng']=env.get('VNPAY_PAY_URL')==SANDBOX
    checks['VNPay Return URL đúng public origin']=env.get('VNPAY_RETURN_URL')==origin+'/api/v1/payments/vnpay/return'
    checks['Frontend URL đúng public origin']=env.get('RELIC_FRONTEND_URL','').rstrip('/')==origin
    checks['CORS origin đã khai báo']=origin in [x.strip().rstrip('/') for x in env.get('RELIC_CORS_ALLOWED_ORIGINS','').split(',')]
    checks['Google Web Client ID đã nạp']=env.get('GOOGLE_CLIENT_ID','').endswith('.apps.googleusercontent.com')
    checks['JWT secret không dùng mặc định local']=len(env.get('RELIC_JWT_SECRET','').encode())>=32 and env.get('RELIC_JWT_SECRET')!=DEV_JWT
    admin=env.get('RELIC_BOOTSTRAP_ADMIN_PASSWORD','')
    checks['Bootstrap admin không dùng mật khẩu demo']=not admin or (len(admin)>=12 and admin!='admin-secret-2026')
    return checks

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--origin',required=True,help='https://domain public của frontend'); args=parser.parse_args()
    origin=args.origin.rstrip('/'); uri=urlsplit(origin)
    if uri.scheme!='https' or not uri.hostname or uri.path or uri.query or uri.fragment or uri.username or uri.password: parser.error('Nhập HTTPS origin không kèm đường dẫn')
    try:
        raw=subprocess.check_output(['docker','inspect','relic-backend'],stderr=subprocess.DEVNULL,text=True)
        env=dict(v.split('=',1) for v in json.loads(raw)[0]['Config']['Env'] if '=' in v)
    except (OSError,subprocess.SubprocessError,ValueError,KeyError,IndexError): parser.error('Không đọc được container relic-backend')
    result=evaluate(env,origin)
    for name,ok in result.items(): print(('PASS' if ok else 'CHECK')+': '+name)
    print('Lưu ý: bootstrap password không chứng minh mật khẩu admin hiện tại; OAuth origins/IPN trên portal và giao dịch thật phải kiểm tra riêng.')
    return 0 if all(result.values()) else 1
if __name__=='__main__': raise SystemExit(main())
