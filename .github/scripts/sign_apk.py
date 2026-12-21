"""Sign release APK using a project-specific PKCS12 key and independent certificate pin."""
import base64
import hashlib
import json
import os
import pathlib
import re
import subprocess
import tempfile

def main():
    expected = os.environ.get("MUSIC_CERT_SHA256", "").strip().replace(":", "").lower()
    if not re.fullmatch(r"[0-9a-f]{64}", expected) or expected == "0" * 64:
        raise SystemExit("Configure repository variable MUSIC_CERT_SHA256")
    raw = os.environ.pop("MUSIC_SIGNING_SECRET", "")
    if not raw:
        raise SystemExit("Configure repository secret MUSIC_SIGNING_SECRET")
    try:
        secret = json.loads(raw)
        key_bytes = base64.b64decode(secret["keystore"], validate=True)
        password = secret["password"]
        if not key_bytes or not isinstance(password, str) or not password:
            raise ValueError()
    except (ValueError, KeyError, TypeError):
        raise SystemExit("Invalid signing secret format") from None
    del raw, secret
    tools = pathlib.Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0"
    source = pathlib.Path("app/build/outputs/apk/release/app-release-unsigned.apk")
    if not source.is_file():
        raise SystemExit("Unsigned release APK not found")
    dist = pathlib.Path("dist")
    dist.mkdir(exist_ok=True)
    target = dist / "Coldrain-Music.apk"
    target.unlink(missing_ok=True)
    try:
        with tempfile.TemporaryDirectory(prefix="music-sign-") as tmp:
            temp = pathlib.Path(tmp)
            key = temp / "music.p12"
            key.write_bytes(key_bytes)
            key.chmod(0o600)
            del key_bytes
            env = dict(os.environ, MUSIC_KEY_PASSWORD=password)
            aligned = temp / "aligned.apk"
            subprocess.run([str(tools / "zipalign"), "-P", "16", "-f", "4", str(source), str(aligned)], check=True)
            subprocess.run([str(tools / "apksigner"), "sign", "--ks", str(key), "--ks-type", "PKCS12", "--ks-key-alias", "coldrain-music", "--ks-pass", "env:MUSIC_KEY_PASSWORD", "--key-pass", "env:MUSIC_KEY_PASSWORD", "--out", str(target), str(aligned)], check=True, env=env)
            verified = subprocess.check_output([str(tools / "apksigner"), "verify", "--verbose", "--print-certs", str(target)], text=True)
            digests = re.findall(r"certificate SHA-256 digest:\s*([0-9a-fA-F]+)", verified)
            if len(digests) != 1 or digests[0].lower() != expected:
                raise SystemExit("Certificate mismatch; refusing to distribute APK")
            subprocess.run([str(tools / "zipalign"), "-c", "-P", "16", "4", str(target)], check=True)
            (dist / "SHA256SUMS.txt").write_text(hashlib.sha256(target.read_bytes()).hexdigest() + "  Coldrain-Music.apk\n", encoding="ascii")
        print("Permanent Coldrain Music certificate verified.")
    except BaseException:
        target.unlink(missing_ok=True)
        (dist / "SHA256SUMS.txt").unlink(missing_ok=True)
        raise

if __name__ == "__main__":
    main()
