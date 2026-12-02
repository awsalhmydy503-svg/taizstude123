"""Offline operator utility. Install cryptography in an isolated environment.
Run only on a trusted administrator computer. Never paste secrets into chat or git.
Usage: python scripts/provision_totp.py USER_UUID
TAIZ_MFA_ENCRYPTION_KEY must be the same 32-byte base64 key configured on the server.
Output contains sensitive enrollment material; deliver securely to the verified account owner.
"""
import base64
import os
import secrets
import sys
import uuid
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

user = str(uuid.UUID(sys.argv[1]))
key = base64.b64decode(os.environ["TAIZ_MFA_ENCRYPTION_KEY"], validate=True)
if len(key) != 32:
    raise ValueError("Expected a 32-byte key")
secret = secrets.token_bytes(20)
nonce = secrets.token_bytes(12)
encrypted = AESGCM(key).encrypt(nonce, secret, user.encode("ascii"))
print("Authenticator setup secret (Base32, SHA1, 6 digits, 30 seconds):")
print(base64.b32encode(secret).decode("ascii"))
print("Encrypted database value (mfa_secret_encrypted):")
print("v1:" + base64.b64encode(nonce + encrypted).decode("ascii"))
