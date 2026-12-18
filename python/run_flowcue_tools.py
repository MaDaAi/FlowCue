"""Entry point used by the FlowCue desktop app (see PythonRunner.java).

Reads one JSON object from stdin and writes one JSON object to stdout.
"""
import sys

from flowcue_tools.cli import main

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:], sys.stdin, sys.stdout))
