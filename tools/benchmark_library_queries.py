#!/usr/bin/env python3
"""Compare legacy and indexed title-window queries with synthetic libraries."""

from __future__ import annotations

import argparse
import sqlite3
import statistics
import time
from collections.abc import Iterable

LEGACY_QUERY = """
SELECT id, title
FROM songs
WHERE isDeleted = 0 AND isUnavailable = 0
ORDER BY title COLLATE NOCASE ASC, id ASC
LIMIT 100
""".strip()

OPTIMIZED_QUERY = """
SELECT id, title
FROM songs
WHERE isDeleted = 0 AND isUnavailable = 0
ORDER BY sortTitle ASC, id ASC
LIMIT 100
""".strip()

INDEX_NAME = "index_songs_isDeleted_isUnavailable_sortTitle"


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--sizes", nargs="+", type=int, default=[1_000, 10_000, 50_000])
    parser.add_argument("--iterations", type=int, default=25)
    return parser.parse_args()


def create_database(row_count: int) -> sqlite3.Connection:
    database = sqlite3.connect(":memory:")
    database.execute("PRAGMA temp_store = MEMORY")
    database.execute(
        """
        CREATE TABLE songs(
            id INTEGER PRIMARY KEY,
            title TEXT NOT NULL,
            sortTitle TEXT COLLATE NOCASE NOT NULL,
            isDeleted INTEGER NOT NULL,
            isUnavailable INTEGER NOT NULL
        )
        """,
    )
    database.executemany(
        """
        INSERT INTO songs(id, title, sortTitle, isDeleted, isUnavailable)
        VALUES(?, ?, ?, 0, 0)
        """,
        song_rows(row_count),
    )
    database.commit()
    return database


def song_rows(row_count: int) -> Iterable[tuple[int, str, str]]:
    for song_id in range(1, row_count + 1):
        title = f"Song {row_count - song_id:08d}"
        yield song_id, title, title


def median_milliseconds(
    database: sqlite3.Connection,
    query: str,
    iterations: int,
) -> float:
    database.execute(query).fetchall()
    measurements = []
    for _ in range(iterations):
        started = time.perf_counter_ns()
        database.execute(query).fetchall()
        measurements.append((time.perf_counter_ns() - started) / 1_000_000)
    return statistics.median(measurements)


def query_plan(database: sqlite3.Connection, query: str) -> str:
    rows = database.execute(f"EXPLAIN QUERY PLAN {query}").fetchall()
    return " | ".join(str(row[3]) for row in rows)


def main() -> None:
    args = parse_args()
    if args.iterations < 1 or any(size < 100 for size in args.sizes):
        raise SystemExit("iterations must be positive and every size must be at least 100")

    print("| rows | legacy median ms | indexed median ms | speedup |")
    print("|---:|---:|---:|---:|")
    plans: list[tuple[int, str, str]] = []
    for row_count in args.sizes:
        database = create_database(row_count)
        legacy_ms = median_milliseconds(database, LEGACY_QUERY, args.iterations)
        legacy_plan = query_plan(database, LEGACY_QUERY)
        database.execute(
            f"""
            CREATE INDEX {INDEX_NAME}
            ON songs(isDeleted, isUnavailable, sortTitle)
            """,
        )
        indexed_ms = median_milliseconds(database, OPTIMIZED_QUERY, args.iterations)
        indexed_plan = query_plan(database, OPTIMIZED_QUERY)
        speedup = legacy_ms / indexed_ms
        print(f"| {row_count:,} | {legacy_ms:.3f} | {indexed_ms:.3f} | {speedup:.1f}x |")
        plans.append((row_count, legacy_plan, indexed_plan))
        database.close()

    print("\nQuery plans:")
    for row_count, legacy_plan, indexed_plan in plans:
        print(f"- {row_count:,} legacy: {legacy_plan}")
        print(f"- {row_count:,} indexed: {indexed_plan}")


if __name__ == "__main__":
    main()
