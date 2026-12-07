#!/usr/bin/env python3
"""Turns the game's session logs into a report and charts.

    python3 tools/analyze_playtest.py                 # every log in playtest_logs/
    python3 tools/analyze_playtest.py some.csv more.csv --out playtest_report

Writes <out>/report.md (always) and, if matplotlib is installed, these charts:
    attempt_NN_health.png   health and damage taken per 2 s, one per level attempt
    level_N_hits.png        where the player was hit, by enemy type, and where they died
    goal_share.png          how alerted enemies of each type spend their time, by goal
    ai_cost.png             AI time per frame over every attempt

Logs come from PlaytestLog.java, one CSV per session. Flags: more than 40 damage in 2 s,
a second hit from off-screen without being seen, and each death with its last hits.
"""
import argparse
import csv
import glob
import os
import sys
from collections import defaultdict

BURST_WINDOW_MS = 2000
BURST_LIMIT = 40           # damage in BURST_WINDOW_MS above this is flagged
AI_FRAME_LIMIT_MS = 4.0    # flag AI frames slower than this

# Reference palette (light mode): text inks, surface, categorical slots in fixed order.
TEXT = "#191919"
TEXT_2 = "#666666"
GRID = "#e5e5e5"
WALL = "#d6d6d6"
SERIES = ["#257de0", "#f47230", "#00b894", "#f2a600", "#ee7fac", "#008a17", "#6a4ce2", "#ec4647"]
OTHER = "#b3b3b3"
CRITICAL = "#dc3c3d"
ARCHETYPES = ["GRUNT", "SKIRMISHER", "AMBUSHER", "BOSS"]
ARCHETYPE_STYLE = {          # color slot + marker shape, so identity never rests on color alone
    "GRUNT": (SERIES[0], "o"),
    "SKIRMISHER": (SERIES[1], "s"),
    "AMBUSHER": (SERIES[2], "^"),
    "BOSS": (TEXT, "D"),
}


def parse_detail(text):
    out = {}
    for part in text.split(";"):
        if "=" in part:
            k, v = part.split("=", 1)
            out[k] = v
    return out


def read_logs(paths):
    """Each file -> list of attempts; an attempt is the rows from one level_start to the next."""
    attempts = []
    for path in paths:
        with open(path, newline="") as f:
            current = None
            for row in csv.DictReader(f):
                try:
                    row["t"] = float(row["level_ms"])
                    row["x"] = float(row["x"])
                    row["y"] = float(row["y"])
                    row["level"] = int(row["level"])
                except (KeyError, ValueError):
                    continue
                row["d"] = parse_detail(row.get("detail", ""))
                if row["event"] == "level_start":
                    current = {"file": os.path.basename(path), "level": row["level"], "rows": [],
                               "map": row["d"].get("map")}
                    attempts.append(current)
                if current is not None:
                    current["rows"].append(row)
    return attempts


def archetype(who):
    return who.split("#")[0] if who else "?"


def summarize(a):
    rows = a["rows"]
    ev = defaultdict(list)
    for r in rows:
        ev[r["event"]].append(r)
    s = {}
    s["duration_s"] = rows[-1]["t"] / 1000 if rows else 0
    s["outcome"] = "died" if ev["player_died"] else "won" if ev["level_won"] else "quit"
    hits = [r for r in ev["enemy_shot"] if r["d"].get("hit") == "1"]
    s["damage"] = sum(int(r["d"].get("dmg", 0)) for r in hits)
    s["hits_taken"] = len(hits)
    s["enemy_shots"] = len(ev["enemy_shot"])
    s["kills"] = sum(1 for r in ev["enemy_killed"] if r["d"].get("by") == "player")
    s["infight_kills"] = sum(1 for r in ev["enemy_killed"] if r["d"].get("by") != "player")
    shots = ev["player_shot"]
    s["player_shots"] = len(shots)
    s["player_accuracy"] = (sum(1 for r in shots if int(r["d"].get("hits", 0)) > 0) / len(shots)) if shots else None
    s["enemies"] = int(ev["level_start"][0]["d"].get("enemies", 0)) if ev["level_start"] else 0
    s["enemies"] += sum(int(r["d"].get("count", 0)) for r in ev["summon"])   # the boss's Grunts count too

    # Worst damage in any 2 s window.
    worst, worst_at, window = 0, None, []
    for r in hits:
        window.append(r)
        while window and window[0]["t"] < r["t"] - BURST_WINDOW_MS:
            window.pop(0)
        total = sum(int(w["d"].get("dmg", 0)) for w in window)
        if total > worst:
            worst, worst_at = total, r["t"]
    s["worst_burst"], s["worst_burst_at"] = worst, worst_at

    # Off-screen hits, and repeats by the same enemy (the fairness rule says that can't happen).
    off = [r for r in hits if r["d"].get("onscreen") == "0"]
    s["offscreen_hits"] = len(off)
    repeats, last_off = 0, {}
    for r in ev["enemy_shot"]:
        who = r["d"].get("who")
        if r["d"].get("onscreen") == "1":
            last_off.pop(who, None)
        elif r["d"].get("hit") == "1":
            if who in last_off:
                repeats += 1
            last_off[who] = r["t"]
    s["offscreen_repeats"] = repeats

    # Last hits before a death.
    s["last_hits"] = []
    if ev["player_died"]:
        t = ev["player_died"][0]["t"]
        before = [r for r in hits if r["t"] <= t][-5:]
        s["last_hits"] = ["%.1fs %s %s dmg %s%s" % (r["t"] / 1000, r["d"].get("who"), r["d"].get("action", ""),
                                                      r["d"].get("dmg"), "" if r["d"].get("onscreen") == "1" else " OFF-SCREEN")
                          for r in before]
        s["died_at"] = (ev["player_died"][0]["x"], ev["player_died"][0]["y"])

    s["boss_phases"] = ["phase %s at %.0fs" % (r["d"].get("phase"), r["t"] / 1000) for r in ev["boss_phase"]]
    s["summons"] = len(ev["summon"])
    samples = [r for r in ev["sample"] if r["t"] >= 1000]   # skip the first second (Java warming up)
    s["ai_ms_max"] = max((float(r["d"].get("ai_ms", 0)) for r in samples), default=0)
    s["ai_ms_avg"] = (sum(float(r["d"].get("ai_ms", 0)) for r in samples) / len(samples)) if samples else 0
    return s, ev


def enemy_accuracy(attempts):
    shots, hits = defaultdict(int), defaultdict(int)
    for a in attempts:
        for r in a["rows"]:
            if r["event"] == "enemy_shot":
                t = archetype(r["d"].get("who"))
                shots[t] += 1
                hits[t] += r["d"].get("hit") == "1"
    return {t: (hits[t], shots[t]) for t in shots}


def goal_time(attempts):
    """ms each archetype spent in each goal once alerted (time before the player shows up is left out)."""
    totals = defaultdict(lambda: defaultdict(float))
    for a in attempts:
        current, alerted_at = {}, {}
        end = a["rows"][-1]["t"] if a["rows"] else 0

        def add(who, goal, since, until):
            start = max(since, alerted_at.get(who, float("inf")))
            if until > start:
                totals[archetype(who)][goal] += until - start

        for r in a["rows"]:
            who = r["d"].get("who")
            if r["event"] == "enemy_alerted":
                alerted_at.setdefault(who, r["t"])
            elif r["event"] == "goal":
                goal, since = current.get(who, (r["d"].get("from"), 0.0))
                add(who, goal, since, r["t"])
                current[who] = (r["d"].get("to"), r["t"])
            elif r["event"] == "enemy_killed":
                goal, since = current.pop(who, ("IDLE", 0.0))
                add(who, goal, since, r["t"])
                alerted_at.pop(who, None)
        for who, (goal, since) in current.items():
            add(who, goal, since, end)
    return totals


def write_report(attempts, summaries, out):
    lines = ["# Playtest report", ""]
    files = sorted({a["file"] for a in attempts})
    died = sum(1 for s in summaries if s["outcome"] == "died")
    won = sum(1 for s in summaries if s["outcome"] == "won")
    lines.append("%d level attempts from %d log file(s): %d won, %d died, %d quit." %
                 (len(attempts), len(files), won, died, len(attempts) - won - died))
    flags = []
    for i, (a, s) in enumerate(zip(attempts, summaries), 1):
        if s["worst_burst"] > BURST_LIMIT:
            flags.append("Attempt %d: %d damage in 2 s at %.0fs (limit %d)" % (i, s["worst_burst"], s["worst_burst_at"] / 1000, BURST_LIMIT))
        if s["offscreen_repeats"]:
            flags.append("Attempt %d: %d repeated off-screen hits by the same enemy" % (i, s["offscreen_repeats"]))
        if s["ai_ms_max"] > AI_FRAME_LIMIT_MS:
            flags.append("Attempt %d: an AI frame took %.1f ms (target %.0f; sampled every 500 ms)" % (i, s["ai_ms_max"], AI_FRAME_LIMIT_MS))
    lines += ["", "## Flags", ""]
    lines += ["- " + f for f in flags] if flags else ["None."]

    lines += ["", "## Attempts", "",
              "| # | Log | Level | Outcome | Time | Damage taken | Worst 2 s | Off-screen hits | Kills | Player accuracy | Boss |",
              "| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |"]
    for i, (a, s) in enumerate(zip(attempts, summaries), 1):
        acc = "-" if s["player_accuracy"] is None else "%.0f%%" % (100 * s["player_accuracy"])
        boss = ", ".join(s["boss_phases"]) + (" (summoned)" if s["summons"] else "") if s["boss_phases"] else "-"
        lines.append("| %d | %s | %d | %s | %.0f s | %d | %d | %d | %d of %d | %s | %s |" % (
            i, a["file"], a["level"], s["outcome"], s["duration_s"], s["damage"], s["worst_burst"],
            s["offscreen_hits"], s["kills"], s["enemies"], acc, boss))

    deaths = [(i, s) for i, s in enumerate(summaries, 1) if s["outcome"] == "died"]
    if deaths:
        lines += ["", "## Deaths", ""]
        for i, s in deaths:
            lines.append("- Attempt %d at (%.1f, %.1f): %s" % (i, s["died_at"][0], s["died_at"][1], "; ".join(s["last_hits"]) or "no hits logged"))

    lines += ["", "## Enemy accuracy", "", "| Type | Hits | Shots | Hit rate |", "| --- | --- | --- | --- |"]
    for t, (h, n) in sorted(enemy_accuracy(attempts).items()):
        lines.append("| %s | %d | %d | %.0f%% |" % (t, h, n, 100 * h / n if n else 0))

    path = os.path.join(out, "report.md")
    with open(path, "w") as f:
        f.write("\n".join(lines) + "\n")
    return path, lines


# ---------------------------------------------------------------- charts (matplotlib, optional)

def style(ax, title=None):
    ax.set_facecolor("white")
    for side in ("top", "right"):
        ax.spines[side].set_visible(False)
    for side in ("left", "bottom"):
        ax.spines[side].set_color(GRID)
    ax.tick_params(colors=TEXT_2, labelsize=9)
    ax.yaxis.grid(True, color=GRID, linewidth=0.8)
    ax.set_axisbelow(True)
    if title:
        ax.set_title(title, loc="left", color=TEXT, fontsize=11, fontweight="bold")


def chart_attempt(plt, i, a, s, ev, out):
    samples = ev["sample"]
    if not samples:
        return None
    hits = [r for r in ev["enemy_shot"] if r["d"].get("hit") == "1"]
    fig, (top, bottom) = plt.subplots(2, 1, figsize=(9, 5.2), sharex=True, gridspec_kw={"height_ratios": [3, 2]})
    fig.patch.set_facecolor("white")
    t = [r["t"] / 1000 for r in samples]
    hp = [int(r["d"].get("health", 0)) for r in samples]
    for r in ev["player_died"]:
        t.append(r["t"] / 1000)
        hp.append(0)
    top.plot(t, hp, color=SERIES[0], linewidth=2, drawstyle="steps-post")
    top.set_ylim(0, max(100, max(hp)) * 1.05)
    style(top, "Attempt %d, level %d: %s after %.0f s" % (i, a["level"], s["outcome"], s["duration_s"]))
    top.set_ylabel("Health", color=TEXT_2, fontsize=9)
    for k, r in enumerate(ev["boss_phase"]):
        top.axvline(r["t"] / 1000, color=TEXT_2, linewidth=1, linestyle=":")
        top.annotate("boss phase %s" % r["d"].get("phase"), (r["t"] / 1000, top.get_ylim()[1]), fontsize=8,
                     color=TEXT_2, ha="right", va="top", xytext=(-3, -2 - 12 * k), textcoords="offset points")
    for r in ev["player_died"]:
        top.plot([r["t"] / 1000], [0], marker="X", markersize=10, color=CRITICAL, markeredgecolor="white",
                 markeredgewidth=1.5, clip_on=False, zorder=5)
        top.annotate("died", (r["t"] / 1000, 0), fontsize=9, color=TEXT, ha="right", xytext=(-8, 6), textcoords="offset points")

    # Damage taken in the trailing 2 s, in 0.25 s steps (one measure, one axis).
    end = s["duration_s"]
    steps = [k * 0.25 for k in range(int(end / 0.25) + 2)]
    burst = [sum(int(r["d"].get("dmg", 0)) for r in hits if x - BURST_WINDOW_MS / 1000 < r["t"] / 1000 <= x) for x in steps]
    bottom.fill_between(steps, burst, step="post", color=SERIES[1], alpha=0.85, linewidth=0)
    bottom.axhline(BURST_LIMIT, color=TEXT_2, linewidth=1, linestyle="--")
    bottom.annotate("limit %d" % BURST_LIMIT, (0, BURST_LIMIT), fontsize=8, color=TEXT_2, xytext=(2, 3), textcoords="offset points")
    bottom.set_ylim(0, max(BURST_LIMIT * 1.3, max(burst or [0]) * 1.15))
    style(bottom)
    bottom.set_ylabel("Damage in last 2 s", color=TEXT_2, fontsize=9)
    bottom.set_xlabel("Seconds into the level", color=TEXT_2, fontsize=9)
    fig.tight_layout()
    path = os.path.join(out, "attempt_%02d_health.png" % i)
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return path


def chart_hit_map(plt, level, attempts, out):
    grid = next((a["map"] for a in attempts if a["map"]), None)
    if not grid:
        return None
    rows = grid.split("/")
    h, w = len(rows), max(len(r) for r in rows)
    fig, ax = plt.subplots(figsize=(w * 0.32 + 2.2, h * 0.32 + 0.9))
    fig.patch.set_facecolor("white")
    ax.set_facecolor("white")
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != "0":
                ax.add_patch(plt.Rectangle((x, y), 1, 1, facecolor=WALL, edgecolor="white", linewidth=0.6))
    for t in ARCHETYPES:
        color, marker = ARCHETYPE_STYLE[t]
        xs, ys = [], []
        for a in attempts:
            for r in a["rows"]:
                if r["event"] == "enemy_shot" and r["d"].get("hit") == "1" and archetype(r["d"].get("who")) == t and "px" in r["d"]:
                    xs.append(float(r["d"]["px"]))
                    ys.append(float(r["d"]["py"]))
        if xs:
            ax.scatter(xs, ys, s=55, marker=marker, color=color, edgecolors="white", linewidths=1.5,
                       label="hit by %s (%d)" % (t.lower(), len(xs)), zorder=3)
    dx = [r["x"] for a in attempts for r in a["rows"] if r["event"] == "player_died"]
    dy = [r["y"] for a in attempts for r in a["rows"] if r["event"] == "player_died"]
    if dx:
        ax.scatter(dx, dy, s=120, marker="X", color=CRITICAL, edgecolors="white", linewidths=1.5,
                   label="died (%d)" % len(dx), zorder=4)
    ax.set_xlim(0, w)
    ax.set_ylim(h, 0)
    ax.set_aspect("equal")
    ax.set_xticks([])
    ax.set_yticks([])
    for side in ax.spines.values():
        side.set_visible(False)
    ax.set_title("Level %d: where the player was hit, over %d attempt(s)" % (level, len(attempts)),
                 loc="left", color=TEXT, fontsize=11, fontweight="bold")
    if ax.get_legend_handles_labels()[0]:
        ax.legend(loc="upper left", bbox_to_anchor=(1.01, 1), frameon=False, fontsize=9, labelcolor=TEXT)
    fig.tight_layout()
    path = os.path.join(out, "level_%d_hits.png" % level)
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return path


def chart_goal_share(plt, attempts, out):
    totals = goal_time(attempts)
    types = [t for t in ARCHETYPES if t in totals and sum(totals[t].values()) > 0]
    if not types:
        return None
    overall = defaultdict(float)
    for t in types:
        for g, ms in totals[t].items():
            overall[g] += ms
    top = [g for g, _ in sorted(overall.items(), key=lambda kv: -kv[1])][:7]   # 7 slots + Other, fixed order
    goals = top + (["Other"] if len(overall) > len(top) else [])
    colors = {g: SERIES[k] for k, g in enumerate(top)}
    colors["Other"] = OTHER
    fig, ax = plt.subplots(figsize=(9, 1.0 + 0.6 * len(types)))
    fig.patch.set_facecolor("white")
    for row, t in enumerate(types):
        total = sum(totals[t].values())
        left = 0.0
        for g in goals:
            ms = sum(v for k, v in totals[t].items() if k not in top) if g == "Other" else totals[t].get(g, 0)
            share = ms / total
            if share <= 0:
                continue
            ax.barh(row, share, left=left, height=0.55, color=colors[g], edgecolor="white", linewidth=2,
                    label=g.replace("_", " ").lower() if row == 0 or g not in [h.get_label() for h in ax.patches] else None)
            if share >= 0.1:
                ax.text(left + share / 2, row, "%.0f%%" % (100 * share), ha="center", va="center", fontsize=8, color=TEXT)
            left += share
    ax.set_yticks(range(len(types)))
    ax.set_yticklabels([t.lower() for t in types], color=TEXT, fontsize=9)
    ax.invert_yaxis()
    ax.set_xlim(0, 1)
    ax.xaxis.set_major_formatter(plt.FuncFormatter(lambda v, _: "%.0f%%" % (100 * v)))
    style(ax, "How enemies spend their time once alerted, by goal")
    ax.yaxis.grid(False)
    handles, labels = ax.get_legend_handles_labels()
    seen, keep = set(), []
    for hdl, lab in zip(handles, labels):
        if lab and lab not in seen:
            seen.add(lab)
            keep.append((hdl, lab))
    ax.legend([k[0] for k in keep], [k[1] for k in keep], loc="upper left", bbox_to_anchor=(0, -0.18),
              ncol=len(keep) if len(keep) <= 5 else (len(keep) + 1) // 2, frameon=False, fontsize=8, labelcolor=TEXT)
    fig.tight_layout()
    path = os.path.join(out, "goal_share.png")
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return path


def chart_ai_cost(plt, attempts, out):
    xs, ys, offset = [], [], 0.0
    for a in attempts:
        samples = [r for r in a["rows"] if r["event"] == "sample"]
        for r in samples:
            xs.append(offset + r["t"] / 1000)
            ys.append(float(r["d"].get("ai_ms", 0)))
        if samples:
            offset += samples[-1]["t"] / 1000 + 5
    if not xs:
        return None
    fig, ax = plt.subplots(figsize=(9, 3))
    fig.patch.set_facecolor("white")
    ax.plot(xs, ys, color=SERIES[0], linewidth=1.2)
    ax.axhline(AI_FRAME_LIMIT_MS, color=TEXT_2, linewidth=1, linestyle="--")
    ax.annotate("%.0f ms target" % AI_FRAME_LIMIT_MS, (xs[0], AI_FRAME_LIMIT_MS), fontsize=8, color=TEXT_2,
                xytext=(2, 3), textcoords="offset points")
    ax.set_ylim(0, max(AI_FRAME_LIMIT_MS * 1.4, max(ys) * 1.1))
    style(ax, "AI time per frame, sampled every 500 ms (attempts back to back)")
    ax.set_ylabel("ms", color=TEXT_2, fontsize=9)
    ax.set_xlabel("Seconds of play", color=TEXT_2, fontsize=9)
    fig.tight_layout()
    path = os.path.join(out, "ai_cost.png")
    fig.savefig(path, dpi=130)
    plt.close(fig)
    return path


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("logs", nargs="*", help="log files or folders (default: playtest_logs/)")
    ap.add_argument("--out", default="playtest_report", help="output folder (default: playtest_report)")
    args = ap.parse_args()

    paths = []
    for p in args.logs or ["playtest_logs"]:
        paths += sorted(glob.glob(os.path.join(p, "*.csv"))) if os.path.isdir(p) else [p]
    if not paths:
        sys.exit("No logs found. Play the game (it writes playtest_logs/session-*.csv) or pass log files.")
    attempts = [a for a in read_logs(paths) if a["rows"]]
    if not attempts:
        sys.exit("The logs have no level attempts in them.")
    os.makedirs(args.out, exist_ok=True)

    results = [summarize(a) for a in attempts]
    summaries = [r[0] for r in results]
    report, lines = write_report(attempts, summaries, args.out)
    print("\n".join(lines))
    print("\nWrote " + report)

    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
        plt.rcParams["font.family"] = "DejaVu Sans"
    except ImportError:
        print("matplotlib isn't installed, so no charts (pip install matplotlib). The report above is complete.")
        return
    made = []
    for i, (a, (s, ev)) in enumerate(zip(attempts, results), 1):
        made.append(chart_attempt(plt, i, a, s, ev, args.out))
    for level in sorted({a["level"] for a in attempts}):
        made.append(chart_hit_map(plt, level, [a for a in attempts if a["level"] == level], args.out))
    made.append(chart_goal_share(plt, attempts, args.out))
    made.append(chart_ai_cost(plt, attempts, args.out))
    made = [m for m in made if m]
    print("Wrote %d chart(s) in %s/" % (len(made), args.out))


if __name__ == "__main__":
    main()
