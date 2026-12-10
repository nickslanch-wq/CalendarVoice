#!/usr/bin/env python3
"""Выпуск кода активации «Не забыть PRO».
Запуск:  python3 make_code.py nezabyt-pro-private.pem покупатель@почта.ru
Приватный ключ хранить только у себя (не в репозитории!)."""
import sys, base64
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
key = serialization.load_pem_private_key(open(sys.argv[1], "rb").read(), None)
payload = ("NZ1:" + sys.argv[2].strip().lower()).encode()
sig = key.sign(payload, ec.ECDSA(hashes.SHA256()))
b = lambda x: base64.urlsafe_b64encode(x).decode().rstrip("=")
print(b(payload) + "." + b(sig))
