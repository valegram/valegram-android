#!/usr/bin/env python3
"""Write a signature-free copy of an APK: drops META-INF/MANIFEST.MF,
META-INF/*.SF, *.RSA, *.DSA, *.EC and the APK Signing Block (v2/v3/v3.1).
Output bytes depend only on the remaining zip entries, so two builds that
differ solely in signing key produce identical output."""
import re
import struct
import sys

SIG = re.compile(rb'^META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))$')


def main(src, dst):
	d = open(src, 'rb').read()
	eocd = d.rfind(b'PK\x05\x06')
	if eocd < 0:
		sys.exit('no EOCD')
	n, cd_size, cd_off = struct.unpack('<HII', d[eocd + 10:eocd + 20])
	if 0xffffffff in (cd_size, cd_off) or n == 0xffff:
		sys.exit('zip64 not supported')
	out, cd, kept, p = bytearray(), bytearray(), 0, cd_off
	for _ in range(n):
		if d[p:p + 4] != b'PK\x01\x02':
			sys.exit('bad central directory')
		flags = struct.unpack('<H', d[p + 8:p + 10])[0]
		csize = struct.unpack('<I', d[p + 20:p + 24])[0]
		nlen, elen, clen = struct.unpack('<HHH', d[p + 28:p + 34])
		lo = struct.unpack('<I', d[p + 42:p + 46])[0]
		rec = d[p:p + 46 + nlen + elen + clen]
		name = d[p + 46:p + 46 + nlen]
		p += len(rec)
		if SIG.match(name):
			continue
		if d[lo:lo + 4] != b'PK\x03\x04':
			sys.exit('bad local header for %r' % name)
		lnlen, lelen = struct.unpack('<HH', d[lo + 26:lo + 30])
		end = lo + 30 + lnlen + lelen + csize
		if flags & 0x08:
			end += 16 if d[end:end + 4] == b'PK\x07\x08' else 12
		new_lo = len(out)
		out += d[lo:end]
		cd += rec[:42] + struct.pack('<I', new_lo) + rec[46:]
		kept += 1
	cd_start = len(out)
	out += cd
	out += struct.pack('<4sHHHHIIH', b'PK\x05\x06', 0, 0, kept, kept, len(cd), cd_start, 0)
	open(dst, 'wb').write(out)
	print('%s -> %s: %d entries kept, %d dropped' % (src, dst, kept, n - kept), file=sys.stderr)


if __name__ == '__main__':
	main(sys.argv[1], sys.argv[2])
