"""Draws the QR images used by the Android scanner test from the real N1 and N2 payloads.

    pip install zxing-cpp==3.2.2 pillow numpy
    python tools/make_test_stickers.py
"""

import re
from pathlib import Path

import numpy as np
import zxingcpp
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "shared/src/commonTest/kotlin/io/github/tunlezah/shedload/sticker/TestStickers.kt"
ASSETS = ROOT / "androidApp/src/androidTest/assets"


def payloads() -> list[bytes]:
    blocks = re.findall(r"payload = (.*?),\n", SOURCE.read_text(), re.S)
    return [bytes.fromhex("".join(re.findall(r'"([0-9a-f]+)"', block))) for block in blocks]


def draw(payload: bytes) -> Image.Image:
    # The real stickers use the lowest error correction level too.
    code = zxingcpp.create_barcode(payload, zxingcpp.BarcodeFormat.QRCode, ec_level="L")
    return Image.fromarray(np.array(code.to_image(scale=6, add_quiet_zones=True)))


def main() -> None:
    n1, n2 = payloads()
    draw(n1).save(ASSETS / "n1.png", optimize=True)

    together = Image.new("L", (900, 600), 200)
    together.paste(draw(n1).resize((250, 250)), (80, 60))
    together.paste(draw(n2).rotate(180).resize((250, 250)), (520, 290))
    together.save(ASSETS / "n1-and-upside-down-n2.png", optimize=True)

    for name, expected in (("n1", [n1]), ("n1-and-upside-down-n2", [n1, n2])):
        found = zxingcpp.read_barcodes(np.array(Image.open(ASSETS / f"{name}.png").convert("L")))
        assert sorted(f.bytes for f in found) == sorted(expected), name
        print(name, "holds", [(f.bytes[22:24].decode(), f.ec_level, f"{f.position}") for f in found])


if __name__ == "__main__":
    main()
