#!/usr/bin/env python3
"""Prepare private Android signing files on a Linux GitHub Actions runner."""

import base64
import binascii
import os
from pathlib import Path
import sys


SIGNING_VARIABLES = (
    "ANDROID_KEYSTORE_BASE64",
    "ANDROID_KEYSTORE_PASSWORD",
    "ANDROID_KEY_ALIAS",
    "ANDROID_KEY_PASSWORD",
)


class SigningConfigurationError(Exception):
    """A signing configuration error whose message is safe for CI logs."""


def escape_property(value):
    """Encode a value for java.util.Properties.load(InputStream)."""
    escapes = {
        "\\": "\\\\",
        "\t": "\\t",
        "\n": "\\n",
        "\r": "\\r",
        "\f": "\\f",
        " ": "\\ ",
        "=": "\\=",
        ":": "\\:",
        "#": "\\#",
        "!": "\\!",
    }
    result = []
    for character in value:
        if character in escapes:
            result.append(escapes[character])
        elif " " <= character <= "~":
            result.append(character)
        else:
            # Java Properties uses UTF-16 code units, including surrogate pairs
            # for characters outside the Basic Multilingual Plane.
            encoded = character.encode("utf-16-be", errors="surrogatepass")
            for offset in range(0, len(encoded), 2):
                unit = int.from_bytes(encoded[offset : offset + 2], "big")
                result.append("\\u{:04x}".format(unit))
    return "".join(result)


def write_private(path, content):
    """Create a new owner-only file; refuse existing files and symlinks."""
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        with os.fdopen(descriptor, "wb") as output:
            os.fchmod(output.fileno(), 0o600)
            output.write(content)
    except BaseException:
        path.unlink(missing_ok=True)
        raise


def prepare_signing():
    missing = [name for name in SIGNING_VARIABLES if not os.environ.get(name)]
    if missing:
        raise SigningConfigurationError(
            "Missing required signing variables: " + ", ".join(missing)
        )

    encoded_keystore = os.environ["ANDROID_KEYSTORE_BASE64"]
    try:
        keystore = base64.b64decode(encoded_keystore, validate=True)
    except (binascii.Error, ValueError):
        raise SigningConfigurationError(
            "ANDROID_KEYSTORE_BASE64 must contain valid Base64 without whitespace."
        ) from None
    if not keystore:
        raise SigningConfigurationError("The decoded signing keystore is empty.")
    if base64.b64encode(keystore).decode("ascii") != encoded_keystore:
        raise SigningConfigurationError(
            "ANDROID_KEYSTORE_BASE64 must use canonical padded Base64 encoding."
        )

    temporary_directory = os.environ.get("RUNNER_TEMP")
    if not temporary_directory:
        raise SigningConfigurationError("RUNNER_TEMP must be set.")
    temporary_directory = Path(temporary_directory)
    if not temporary_directory.is_absolute() or not temporary_directory.is_dir():
        raise SigningConfigurationError(
            "RUNNER_TEMP must point to an existing absolute directory."
        )
    if not hasattr(os, "fchmod"):
        raise SigningConfigurationError(
            "A POSIX runner is required to enforce owner-only file permissions."
        )

    keystore_path = temporary_directory / "koreplay-release.jks"
    properties_path = Path.cwd() / "keystore.properties"
    values = (
        ("storeFile", str(keystore_path)),
        ("storePassword", os.environ["ANDROID_KEYSTORE_PASSWORD"]),
        ("keyAlias", os.environ["ANDROID_KEY_ALIAS"]),
        ("keyPassword", os.environ["ANDROID_KEY_PASSWORD"]),
    )
    properties = "".join(
        "{}={}\n".format(name, escape_property(value)) for name, value in values
    ).encode("ascii")

    created_files = []
    try:
        for path, content in (
            (keystore_path, keystore),
            (properties_path, properties),
        ):
            write_private(path, content)
            created_files.append(path)
    except BaseException:
        for path in reversed(created_files):
            path.unlink(missing_ok=True)
        raise


def main():
    try:
        prepare_signing()
    except SigningConfigurationError as error:
        print("Signing preparation failed: " + str(error), file=sys.stderr)
        return 1
    except FileExistsError:
        print(
            "Signing preparation failed: an output file already exists; "
            "remove stale signing files before retrying.",
            file=sys.stderr,
        )
        return 1
    except OSError:
        # Filesystem exceptions may include sensitive paths. Never log their
        # details, environment values, or a traceback from signing preparation.
        print(
            "Signing preparation failed: unable to create private signing files; "
            "check runner directory permissions and free space.",
            file=sys.stderr,
        )
        return 1
    print("Private Android signing files are ready.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
