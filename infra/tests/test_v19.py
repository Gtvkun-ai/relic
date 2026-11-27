"""Unit test chính sách deploy; không gọi Docker/GHCR thật."""
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import MagicMock, patch
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import v19_deploy as d
from v19_release import compatibility, IMAGES
from v19_prepare_env import generate, KEYS


def manifest(sha='a'*40):
    return dict(version=1, repository='owner/relic', commit=sha, compatibility=compatibility(),
                images={r: f'ghcr.io/owner/relic/{r}@sha256:'+sha[0]*64 for r in IMAGES})


class PolicyTest(unittest.TestCase):
    def test_manifest_valid(self):
        self.assertEqual(d.validate_manifest(manifest())['commit'], 'a'*40)

    def test_no_latest(self):
        m = manifest(); m['images']['core'] = 'ghcr.io/owner/relic/core:latest'
        with self.assertRaises(ValueError): d.validate_manifest(m)

    def test_no_foreign_digest(self):
        m = manifest(); m['images']['core'] = 'ghcr.io/other/relic/core@sha256:'+'a'*64
        with self.assertRaises(ValueError): d.validate_manifest(m)

    def test_no_missing_worker(self):
        m = manifest(); del m['images']['worker']
        with self.assertRaises(ValueError): d.validate_manifest(m)

    def test_schema_mismatch(self):
        m = manifest(); m['compatibility']['schema'] = 'changed'
        with self.assertRaises(ValueError): d.validate_manifest(m)

    def test_transition_reject_repo_change(self):
        a, b = manifest(), manifest('b'*40); b['repository'] = 'another/relic'
        with self.assertRaises(ValueError): d.guard_transition(a,b)

    def test_transition_reject_schema_change(self):
        a,b = manifest(), manifest('b'*40); b['compatibility']['schema']='changed'
        with self.assertRaises(ValueError): d.guard_transition(a,b)

    def test_prepare_env_secrets_unique(self):
        content = generate('', 'https://staging.example.com','admin@example.com','')
        values = dict(line.split('=',1) for line in content.splitlines())
        self.assertEqual(len({values[k] for k in KEYS}), len(KEYS))
        self.assertTrue(all(len(values[k])==64 for k in KEYS))
        self.assertEqual(values['RELIC_MAIL_ENABLED'], 'false')
        self.assertEqual(values['VNPAY_RETURN_URL'], 'https://staging.example.com/api/v1/payments/vnpay/return')

    def test_prepare_env_reject_http(self):
        with self.assertRaises(ValueError): generate('', 'http://example.com','admin@example.com','')

    def test_config_reject_public_database(self):
        stage=d.Stage(Path('/tmp/env'),manifest())
        stage.run=MagicMock(return_value=json.dumps({'services':{'postgres':{'ports':[{'target':5432,'host_ip':'0.0.0.0'}]}}}))
        with self.assertRaisesRegex(ValueError,'Port công khai'): stage.validate()

    def test_success_commits_state(self):
        with tempfile.TemporaryDirectory() as tmp:
            state=Path(tmp); a,b=manifest(),manifest('b'*40); stage=MagicMock()
            d.deploy_locked(state,Path('/tmp/env'),b,a,stage,False,False)
            self.assertEqual(json.loads((state/'current.json').read_text()),b)
            self.assertEqual(json.loads((state/'previous.json').read_text()),a)
            self.assertFalse((state/'pending.json').exists())

    def test_failure_rolls_back_but_release_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            state=Path(tmp); a,b=manifest(),manifest('b'*40); stage=MagicMock()
            d.atomic_json(state/'current.json',a)
            stage.activate.side_effect=RuntimeError('health fail')
            with patch.object(d,'Stage') as factory:
                with self.assertRaises(RuntimeError): d.deploy_locked(state,Path('/tmp/env'),b,a,stage,False,False)
                factory.return_value.activate.assert_called_once()
            self.assertEqual(json.loads((state/'current.json').read_text()),a)
            self.assertFalse((state/'pending.json').exists())

    def test_failed_rollback_preserves_pending(self):
        with tempfile.TemporaryDirectory() as tmp:
            state=Path(tmp); a,b=manifest(),manifest('b'*40); stage=MagicMock()
            d.atomic_json(state/'current.json',a)
            stage.activate.side_effect=RuntimeError('health fail')
            with patch.object(d,'Stage') as factory:
                factory.return_value.activate.side_effect=RuntimeError('rollback fail')
                with self.assertRaises(RuntimeError): d.deploy_locked(state,Path('/tmp/env'),b,a,stage,False,False)
            self.assertEqual(json.loads((state/'pending.json').read_text()),b)
            self.assertEqual(json.loads((state/'current.json').read_text()),a)

    def test_failed_first_deploy_preserves_pending(self):
        with tempfile.TemporaryDirectory() as tmp:
            state=Path(tmp); stage=MagicMock(); stage.bootstrap.side_effect=RuntimeError('bootstrap fail')
            with self.assertRaises(RuntimeError): d.deploy_locked(state,Path('/tmp/env'),manifest(),None,stage,True,False)
            self.assertTrue((state/'pending.json').exists())
            self.assertFalse((state/'current.json').exists())

if __name__ == '__main__': unittest.main()
