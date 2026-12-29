#!/usr/bin/env python3
"""Replaces the signature of an APK with the DialFlow delivery key (APK Signature Scheme v2, RSA, SHA-256).

Works without the Android SDK so that a build made in CI can be signed where the key lives. The key never
goes to CI and never enters Git. minSdk is 26, so v2 alone is enough. Always verify the result with apksigner.
Usage: sign-apk.py <key directory> <input.apk> <output.apk>
The directory holds delivery.p12 and delivery.pass. See SIGNING.md.
"""
import hashlib
import pathlib
import struct
import sys

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding
from cryptography.hazmat.primitives.serialization import pkcs12

MAGIC = b"APK Sig Block 42"
RSA_PKCS1_SHA256 = 0x0103
V2_BLOCK = 0x7109871A


def prefixed(data):
    return struct.pack("<I", len(data)) + data


def split(apk):
    """Returns entries without any old signing block, the central directory and the end record."""
    end = apk.rfind(b"PK\x05\x06")
    if end < 0 or end + 22 + struct.unpack_from("<H", apk, end + 20)[0] != len(apk):
        raise SystemExit("Not a plain ZIP file")
    size, start = struct.unpack_from("<II", apk, end + 12)
    if start + size != end:
        raise SystemExit("Unexpected ZIP layout")
    entries = start
    if apk[start - 16:start] == MAGIC:
        entries = start - struct.unpack_from("<Q", apk, start - 24)[0] - 8
    return apk[:entries], apk[start:end], apk[end:]


def digest(sections):
    chunks = [s[i:i + (1 << 20)] for s in sections for i in range(0, len(s), 1 << 20)]
    parts = b"".join(hashlib.sha256(b"\xa5" + struct.pack("<I", len(c)) + c).digest() for c in chunks)
    return hashlib.sha256(b"\x5a" + struct.pack("<I", len(chunks)) + parts).digest()


def main(keys, source, target):
    keys = pathlib.Path(keys)
    secret = (keys / "delivery.pass").read_text().strip().encode()
    key, certificate, _ = pkcs12.load_key_and_certificates((keys / "delivery.p12").read_bytes(), secret)
    entries, directory, end = split(pathlib.Path(source).read_bytes())
    # While hashing, the end record points at the signing block, which starts right after the entries.
    pointed = end[:16] + struct.pack("<I", len(entries)) + end[20:]
    value = digest([entries, directory, pointed])
    der = certificate.public_bytes(serialization.Encoding.DER)
    signed = (prefixed(prefixed(struct.pack("<I", RSA_PKCS1_SHA256) + prefixed(value)))
              + prefixed(prefixed(der)) + prefixed(b""))
    signature = key.sign(signed, padding.PKCS1v15(), hashes.SHA256())
    public = key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    signer = (prefixed(signed) + prefixed(prefixed(struct.pack("<I", RSA_PKCS1_SHA256) + prefixed(signature)))
              + prefixed(public))
    block = prefixed(prefixed(signer))
    pair = struct.pack("<QI", len(block) + 4, V2_BLOCK) + block
    size = len(pair) + 24
    signing = struct.pack("<Q", size) + pair + struct.pack("<Q", size) + MAGIC
    end = end[:16] + struct.pack("<I", len(entries) + len(signing)) + end[20:]
    result = entries + signing + directory + end
    pathlib.Path(target).write_bytes(result)
    print("Certificate SHA-256", hashlib.sha256(der).hexdigest())
    print("File SHA-256", hashlib.sha256(result).hexdigest())


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
