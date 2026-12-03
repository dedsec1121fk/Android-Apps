import base64
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

source, output = sys.argv[1:]
bundle = json.loads(os.environ.pop("TEST_SIGNING_BUNDLE"))
signer = Path(os.environ["ANDROID_HOME"]) / "build-tools/36.0.0/apksigner"
with tempfile.TemporaryDirectory() as tmp:
    key = Path(tmp) / "key.p12"
    key.write_bytes(base64.b64decode(bundle["keystore"], validate=True))
    env = dict(os.environ, SIGNING_PASS=bundle["password"])
    subprocess.run([signer, "sign", "--ks", key, "--ks-key-alias", "dedsec-test",
                    "--ks-pass", "env:SIGNING_PASS", "--key-pass", "env:SIGNING_PASS",
                    "--v4-signing-enabled", "false", "--out", output, source], env=env, check=True)
result = subprocess.check_output([signer, "verify", "--print-certs", output], text=True)
if "8468565a2fbeabcf83725e3db0a71784c2fd0171dcf7705daef8a8a39177980d" not in result:
    raise SystemExit("Unexpected File Explorer signing identity")
