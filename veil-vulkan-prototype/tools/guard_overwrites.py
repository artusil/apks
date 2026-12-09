# An @Overwrite must repeat the target's modifiers exactly. Mixin refuses to apply
# (and aborts startup) when they differ, which is how 0.4.0 died on
#   VeilRenderSystem.maxCombinedTextureUnits - `public static int` in Veil 4.3.2,
#   declared here as an instance method. javap prints each method as a header line
#   followed by its descriptor, flags and annotations, so walk those blocks and
#   reject any @Overwrite whose flags say ACC_STATIC.
import glob, re, subprocess, sys

HEAD = re.compile(r'^  (?P<head>\S[^\n]*\([^\n]*\);)\s*$')

bad, checked = [], 0
for path in sorted(glob.glob(sys.argv[1] if len(sys.argv) > 1 else '/tmp/veil-classes/veilbridge/veil/*.class')):
    dump = subprocess.run(['javap', '-v', '-p', path], capture_output=True, text=True).stdout
    head, block = None, []
    blocks = []
    for line in dump.splitlines() + ['  END();']:
        if HEAD.match(line):
            if head is not None:
                blocks.append((head, '\n'.join(block)))
            head, block = HEAD.match(line).group('head'), []
        elif head is not None:
            block.append(line)
    for head, block in blocks:
        if 'mixin.Overwrite' not in block:
            continue
        checked += 1
        flags = re.search(r'flags: \(([^)]*)\)', block)
        if 'static' in head.split('(')[0] or (flags and 'static' in flags.group(1)):
            bad.append(f'{path.rsplit("/", 1)[-1]}: {head.strip()}')

if bad:
    print('::error::GUARD @Overwrite must not be static: ' + '; '.join(bad))
    sys.exit(1)
print(f'guard ok: {checked} @Overwrite methods, none static')
