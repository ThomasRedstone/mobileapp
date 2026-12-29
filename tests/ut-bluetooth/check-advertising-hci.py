#!/usr/bin/env python3
"""Validate extended advertising HCI lengths and responses in a btmon -t log."""
import argparse
import re
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('capture', type=Path)
args = parser.parse_args()
lines = args.capture.read_text().splitlines()
commands = {0x37: 0, 0x38: 0}
responses = {0x37: 0, 0x38: 0}
errors = []
for index, line in enumerate(lines):
    match = re.search(r'\(0x08\|0x00(37|38)\)', line)
    if not match:
        continue
    opcode = int(match[1], 16)
    if line.startswith('< HCI Command:'):
        size = int(re.search(r'plen (\d+)', line)[1])
        data_line = next((s for s in lines[index + 1:index + 10] if 'Data length:' in s), None)
        if data_line is None:
            errors.append(f'line {index + 1}: no data length')
            continue
        length = int(data_line.split(':')[-1].strip(), 16)
        commands[opcode] += 1
        if size != 4 + length:
            errors.append(f'line {index + 1}: opcode 0x20{opcode:02x}, plen={size}, expected={4 + length}')
    else:
        status = next((s for s in lines[index + 1:index + 4] if 'Status:' in s), None)
        if status:
            responses[opcode] += 1
            if not re.search(r'Status: Success \(0x00\)', status):
                errors.append(f'line {index + 1}: {status.strip()}')
for opcode in commands:
    if not commands[opcode] or responses[opcode] != commands[opcode]:
        errors.append(f'opcode 0x20{opcode:02x}: commands={commands[opcode]}, responses={responses[opcode]}')
print(f'Commands: {commands}; responses: {responses}')
if errors:
    print('\n'.join(errors))
    raise SystemExit(1)
print('PASS: all extended advertising data commands have exact lengths and successful responses')
