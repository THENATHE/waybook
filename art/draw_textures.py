#!/usr/bin/env python3
"""Draws Waybook's textures: art/draw_textures.py. Everything here is original work."""
from pathlib import Path

from PIL import Image

ASSETS = Path(__file__).resolve().parent.parent / 'src/main/resources/assets/waybook'

PALETTE = {
    '.': (0, 0, 0, 0),
    # Leather, dark to light
    'a': '#2f1a0e', 'b': '#54301a', 'c': '#7a4a28', 'd': '#9c6538',
    # Paper
    'p': '#b99f6e', 'q': '#dcc793', 'r': '#f1e3bb',
    # The land and sea on the cover
    'g': '#5d8a3a', 'h': '#7fb04e', 's': '#3f6fb0', 't': '#5b92d6',
    # The way, and the place it leads to
    'x': '#c22f2a', 'y': '#e8594b',
    # The feather, its shaft, and ink
    'e': '#1d2433', 'f': '#3f5478', 'i': '#6f8db8', 'j': '#e6dcc0', 'o': '#141019',
    'm': '#d9a441', 'n': '#f5d67b',
}

ATLAS = [
    '................',
    '..aaaaaaaaaaa...',
    '.abddddddddddb..',
    '.acqqqqqqqqqcda.',
    '.acqttssrhhqcda.',
    '.acqtssrhhgqcqa.',
    '.acqssrhxhgqcra.',
    '.acqsrhhrhhqcqa.',
    '.acqrhhrhhrqcra.',
    '.acqhrrhhrsqcqa.',
    '.acqrhhhrstqcra.',
    '.acqxhhrsttqcqa.',
    '.acqqqqqqqqqcra.',
    '.abccccmnccccqa.',
    '..aaaaammaaaaa..',
    '................',
]

# A dark feather with a brass nib and a drop of ink
QUILL = [
    '.............ee.',
    '...........eefe.',
    '..........effie.',
    '.........effiie.',
    '........effijfe.',
    '.......effijffe.',
    '......effijffe..',
    '.....effijffe...',
    '.....efijffe....',
    '....efijffe.....',
    '....eijfee......',
    '....ejee........',
    '...mne..........',
    '..mne...........',
    '..om............',
    '.oo.............',
]

# White, since the game gives it the color of the mark.
PIN = [
    '..kkkk..',
    '.kwwwwk.',
    'kwwwwwvk',
    'kwwkkwvk',
    'kwwkkvvk',
    '.kwwvvk.',
    '..kwvk..',
    '...kk...',
]

GRAVE = [
    '..kkkk..',
    '.kuuuuk.',
    'kuukkuzk',
    'kukkkkzk',
    'kuukkuzk',
    'kuukkuzk',
    'kuuuuzzk',
    'kkkkkkkk',
]

PALETTE.update({'k': '#1c1c1c', 'w': '#ffffff', 'v': '#c4c4c4', 'u': '#a9a9ad', 'z': '#77777d'})


def color(key):
    value = PALETTE[key]
    return value if isinstance(value, tuple) else tuple(bytes.fromhex(value[1:])) + (255,)


def draw(rows, path):
    width = len(rows[0])
    assert all(len(row) == width for row in rows), path
    image = Image.new('RGBA', (width, len(rows)))
    image.putdata([color(key) for row in rows for key in row])
    target = ASSETS / path
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)
    return image


atlas = draw(ATLAS, 'textures/item/atlas.png')
draw(QUILL, 'textures/item/quill.png')
draw(PIN, 'textures/map/decorations/pin.png')
draw(GRAVE, 'textures/map/decorations/grave.png')
atlas.resize((128, 128), Image.Resampling.NEAREST).save(ASSETS / 'icon.png')
