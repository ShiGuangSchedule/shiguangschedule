#!/usr/bin/env python3
"""生成贡献者 JSON 与头像。"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import shutil
import sys
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from urllib import error, request

from PIL import Image, ImageDraw, ImageFont, UnidentifiedImageError

REPO_APP = "ShiGuangSchedule/shiguangschedule"
REPO_JIAOWU = "ShiGuangSchedule/shiguang_warehouse"

AVATAR_SIZE = 48
AVATAR_QUALITY = 75
PER_PAGE = 100
MAX_RETRIES = 3
MAX_WORKERS = 8

EXCLUDE_USERS = frozenset(
    {
        "github-actions",
        "dependabot[bot]",
        "renovate[bot]",
        "some-ai-bot",
    }
)

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_BASE_DIR = REPO_ROOT / "shared/src/commonMain/composeResources/files/contributors_data"


def warn(message: str) -> None:
    print(message, file=sys.stderr)


def retry_delay(headers: object, attempt: int) -> float:
    reset = None
    try:
        reset = headers.get("X-RateLimit-Reset")  # type: ignore[attr-defined]
    except AttributeError:
        pass
    if reset:
        try:
            wait = float(reset) - time.time() + 1
            if 0 < wait <= 120:
                return wait
        except (TypeError, ValueError):
            pass
    return min(2**attempt, 30)


def fetch_bytes(url: str, token: str | None = None, *, timeout: int = 30) -> bytes:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "shiguang-contributors-generator",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"

    last_error: Exception | None = None
    for attempt in range(1, MAX_RETRIES + 1):
        req = request.Request(url, headers=headers)
        try:
            with request.urlopen(req, timeout=timeout) as response:
                return response.read()
        except error.HTTPError as exc:
            body = exc.read().decode("utf-8", errors="replace")
            try:
                message = json.loads(body).get("message", body[:200])
            except json.JSONDecodeError:
                message = body[:200]
            last_error = RuntimeError(f"HTTP {exc.code}: {message}")
            if exc.code in (403, 429, 500, 502, 503, 504) and attempt < MAX_RETRIES:
                delay = retry_delay(exc.headers, attempt)
                warn(f"重试 {attempt}/{MAX_RETRIES}: {url} ({delay:.0f}s)")
                time.sleep(delay)
                continue
            break
        except (error.URLError, TimeoutError, OSError) as exc:
            last_error = exc
            if attempt < MAX_RETRIES:
                delay = min(2**attempt, 30)
                warn(f"重试 {attempt}/{MAX_RETRIES}: {url} ({delay}s)")
                time.sleep(delay)
                continue
            break

    raise RuntimeError(f"请求失败: {url} ({last_error})")


def fetch_json(url: str, token: str | None = None) -> object:
    raw = fetch_bytes(url, token)
    try:
        return json.loads(raw.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"响应不是合法 JSON: {url} ({exc})") from exc


def fetch_contributors(repo: str, token: str | None) -> list[dict]:
    api = f"https://api.github.com/repos/{repo}/contributors"
    result: list[dict] = []
    page = 1

    while True:
        data = fetch_json(f"{api}?per_page={PER_PAGE}&page={page}", token)
        if not isinstance(data, list):
            message = data.get("message", "格式非法") if isinstance(data, dict) else "格式非法"
            raise RuntimeError(f"获取 {repo} 第 {page} 页失败: {message}")
        if not data:
            break
        result.extend(data)
        if len(data) < PER_PAGE:
            break
        page += 1
        if page > 100:
            raise RuntimeError(f"{repo} 贡献者页数异常")

    return [item for item in result if item.get("login") and item["login"] not in EXCLUDE_USERS]


def to_internal(raw: list[dict]) -> list[dict]:
    return [
        {
            "id": item["id"],
            "name": item["login"],
            "url": item.get("html_url", ""),
            "avatar_url": item.get("avatar_url", ""),
        }
        for item in raw
    ]


def avatar_url(base: str) -> str:
    separator = "&" if "?" in base else "?"
    return f"{base}{separator}s={AVATAR_SIZE}"


def placeholder_image(name: str) -> Image.Image:
    digest = hashlib.sha256(name.encode("utf-8")).digest()
    color = (digest[0] // 2 + 40, digest[1] // 2 + 40, digest[2] // 2 + 40)
    image = Image.new("RGB", (AVATAR_SIZE, AVATAR_SIZE), color)
    draw = ImageDraw.Draw(image)
    text = name[:1].upper()
    try:
        font = ImageFont.load_default(size=AVATAR_SIZE // 2)
    except TypeError:
        font = ImageFont.load_default()
    try:
        left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
        x = (AVATAR_SIZE - (right - left)) / 2 - left
        y = (AVATAR_SIZE - (bottom - top)) / 2 - top
    except AttributeError:
        x, y = AVATAR_SIZE // 3, AVATAR_SIZE // 4
    draw.text((x, y), text, fill="white", font=font)
    return image


def process_avatar(entry: dict, avatar_dir: Path) -> None:
    target = avatar_dir / f"{entry['id']}.webp"
    if target.exists():
        return

    try:
        raw = fetch_bytes(avatar_url(entry["avatar_url"]), timeout=20)
        with Image.open(io.BytesIO(raw)) as source:
            image = source.convert("RGBA").resize((AVATAR_SIZE, AVATAR_SIZE), Image.Resampling.LANCZOS)
            image.save(target, format="WEBP", quality=AVATAR_QUALITY, method=6)
    except (RuntimeError, UnidentifiedImageError, OSError, ValueError) as exc:
        warn(f"{entry['name']} 头像处理失败，使用占位图: {exc}")
        placeholder_image(entry["name"]).save(target, format="WEBP", quality=AVATAR_QUALITY, method=6)


def public_list(entries: list[dict]) -> list[dict]:
    return [
        {"name": item["name"], "url": item["url"], "avatar": f"avatars/{item['id']}.webp"}
        for item in entries
    ]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=DEFAULT_BASE_DIR,
        help=f"输出目录（默认: {DEFAULT_BASE_DIR}）",
    )
    args = parser.parse_args()

    base_dir: Path = args.output_dir
    avatar_dir = base_dir / "avatars"
    output_json = base_dir / "contributors.json"

    if base_dir.exists():
        shutil.rmtree(base_dir)
    avatar_dir.mkdir(parents=True, exist_ok=True)

    token = os.environ.get("GITHUB_TOKEN") or None
    app_dev = to_internal(fetch_contributors(REPO_APP, token))
    jiaowu_adapter = to_internal(fetch_contributors(REPO_JIAOWU, token))

    unique: dict[int, dict] = {}
    for item in app_dev + jiaowu_adapter:
        unique.setdefault(item["id"], item)

    with ThreadPoolExecutor(max_workers=MAX_WORKERS) as pool:
        futures = [pool.submit(process_avatar, item, avatar_dir) for item in unique.values()]
        for future in as_completed(futures):
            future.result()

    payload = {"app_dev": public_list(app_dev), "jiaowu_adapter": public_list(jiaowu_adapter)}
    output_json.write_text(
        json.dumps(payload, ensure_ascii=False, separators=(",", ":")) + "\n",
        encoding="utf-8",
    )
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RuntimeError as exc:
        print(f"错误: {exc}", file=sys.stderr)
        raise SystemExit(1) from exc
