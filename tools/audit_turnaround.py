"""Check the moving head in the saved video using coordinates from the generated source."""
import json
import statistics
import sys
from pathlib import Path

from audit_movie import ROOT, audit_audio, luma, times


def patch(original, saved, index, rect):
    left, top, right, bottom = rect
    offsets = [480 * (index * 320 + y) + x for y in range(top, bottom) for x in range(left, right)]
    def flat(image):
        return statistics.mean(abs(image[p] - image[p + d]) <= 3 for p in offsets for d in (1, 480))
    return {
        "change_mae": round(statistics.mean(abs(original[p] - saved[p]) for p in offsets), 3),
        "source_flat": round(flat(original), 4),
        "saved_flat": round(flat(saved), 4),
    }


def audit(directory):
    source = ROOT / "app/src/androidTest/assets/turnaround.mp4"
    output = directory / "turnaround-saved.mp4"
    original, saved = luma(source), luma(output)
    assert len(original) == len(saved) == 13 * 480 * 320
    expected = [i / 5 for i in range(13)]
    assert times(source) == times(output) == expected
    rows = []
    poses = ("rear", "rear", "profile", "front", "profile", "rear", "rear", "rear",
             "rear", "profile", "front", "profile", "rear")
    for i, pose in enumerate(poses):
        x = 141 + 9*i
        # Include scalp and both sides of the face or rear silhouette.
        head = patch(original, saved, i, (x-15, 21, x+14, 49))
        clothes = patch(original, saved, i, (x-31, 125, x+30, 190))
        assert head["change_mae"] > 10 and head["saved_flat"] > .75, (i, head)
        assert head["saved_flat"] - head["source_flat"] > .12, (i, head)
        assert clothes["change_mae"] < 5, (i, clothes)
        rows.append(dict(frame=i, orientation=pose, head=head, unselected_clothes=clothes))
    plan = json.loads((directory / "turnaround-frames.json").read_text())
    assert 0 in plan["baseline_gaps"] and len(plan["frames"]) == 13
    assert all(row["boxes"] and not row["issue"] for row in plan["frames"])
    replacement = json.loads((directory / "turn-replacement.json").read_text())
    for i in range(2, 9):
        assert i in replacement["review"] and replacement["head_masks"][i] == 0
    return dict(frames=rows, pts_seconds=expected, audio=audit_audio(source, output),
                replacement_review=replacement["review"])


if __name__ == "__main__":
    print(json.dumps(audit(Path(sys.argv[1])), indent=2))
