import sys
import unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from v20_acceptance import percentile, signed_ipn, TEST_MERCHANT, TEST_SECRET, BASE
from v20_check_config import evaluate, SANDBOX, DEV_JWT
import hashlib, hmac, urllib.parse

class V20Test(unittest.TestCase):
    def test_nearest_rank(self):
        self.assertEqual(percentile(list(range(1,101)),.95),95)
        self.assertEqual(percentile([1],.95),1)
        with self.assertRaises(ValueError): percentile([], .95)
    def test_synthetic_ipn_signature(self):
        f=signed_ipn('ref',125); signature=f.pop('vnp_SecureHash')
        s='vnp_Amount=12500&vnp_ResponseCode=00&vnp_TmnCode='+TEST_MERCHANT+'&vnp_TransactionNo=123456789&vnp_TransactionStatus=00&vnp_TxnRef=ref'
        self.assertEqual(signature,hmac.new(TEST_SECRET.encode(),s.encode(),hashlib.sha512).hexdigest())
        self.assertEqual(urllib.parse.urlsplit(BASE).hostname,'127.0.0.1')
    def test_config_detects_defaults_without_echoing_secrets(self):
        r=evaluate({'RELIC_JWT_SECRET':DEV_JWT,'RELIC_BOOTSTRAP_ADMIN_PASSWORD':'admin-secret-2026'},'https://demo.example.com')
        self.assertFalse(r['JWT secret không dùng mặc định local']); self.assertFalse(r['Bootstrap admin không dùng mật khẩu demo']); self.assertFalse(r['VNPay hash secret đã nạp'])
    def test_complete_config(self):
        origin='https://demo.example.com'; r=evaluate({'VNPAY_TMN_CODE':'TEST0001','VNPAY_HASH_SECRET':'test-secret','VNPAY_PAY_URL':SANDBOX,'VNPAY_RETURN_URL':origin+'/api/v1/payments/vnpay/return','RELIC_FRONTEND_URL':origin+'/','RELIC_CORS_ALLOWED_ORIGINS':'http://localhost:5173,'+origin,'GOOGLE_CLIENT_ID':'test.apps.googleusercontent.com','RELIC_JWT_SECRET':'x'*64,'RELIC_BOOTSTRAP_ADMIN_PASSWORD':'local-random-password'},origin)
        self.assertTrue(all(r.values()))
