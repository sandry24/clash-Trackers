#!/usr/bin/env python3
"""Draws docs/chip_downloads.svg: the "Downloads" pill for the README, in the same style as the other chips.

Usage: tools/make_downloads_chip.py [count]
Without a count it asks the GitHub API for the total over all releases (needs network; GITHUB_TOKEN is used if set).
"""
import json, math, os, sys, urllib.request

REPO = "Killersparrow1/clash-Trackers"
OUT = os.environ.get("CHIP_OUT") or os.path.join(os.path.dirname(__file__), "..", "docs", "chip_downloads.svg")


def total() -> int:
    req = urllib.request.Request(f"https://api.github.com/repos/{REPO}/releases?per_page=100")
    if os.environ.get("GITHUB_TOKEN"):
        req.add_header("Authorization", "Bearer " + os.environ["GITHUB_TOKEN"])
    with urllib.request.urlopen(req, timeout=30) as r:
        return sum(a["download_count"] for rel in json.load(r) for a in rel["assets"])


def scallop(cx, cy, r, lobes=12, depth=0.09):
    pts = []
    for i in range(240):
        a = i / 240 * 2 * math.pi
        rr = r * (1 + depth * math.cos(lobes * a))
        pts.append(f"{cx + rr * math.cos(a):.1f},{cy + rr * math.sin(a):.1f}")
    return " ".join(pts)


def main():
    n = int(sys.argv[1]) if len(sys.argv) > 1 else total()
    label = f"{n:,}"
    width = 210 + 15 * len(label)
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="56" viewBox="0 0 {width} 56" role="img" aria-label="{label} downloads">
  <rect width="{width}" height="56" rx="28" fill="#4a3a58"/>
  <polygon points="{scallop(28, 28, 20)}" fill="#7e6aa0"/>
  <path d="M28 16v13m0 0l-6-6m6 6l6-6M20 35h16" fill="none" stroke="#fff" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
  <text x="58" y="36" font-family="'Segoe UI', 'Helvetica Neue', Arial, sans-serif" font-size="21" font-weight="700" fill="#fff">Downloads</text>
  <text x="{width - 20}" y="36" text-anchor="end" font-family="'Segoe UI', 'Helvetica Neue', Arial, sans-serif" font-size="21" font-weight="700" fill="#d9c8f5">{label}</text>
</svg>
'''
    with open(OUT, "w") as f:
        f.write(svg)
    print("wrote", os.path.normpath(OUT), "with", label)


main()
