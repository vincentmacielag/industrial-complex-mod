# ic_core

Shared foundation for every Industrial Complex package. Tests and zero-allocation proofs live
beside each file.

## Tables (`table.blood`)
`Table.parse(text)`, `.len()`, `.col(name)->u64`, `.row(id)->Option<u64>`,
`.text(row,col)->view str`, `.int(row,col)->i64`, `.num(row,col)->f64`.

## Money (`money.blood`)
`ic_core.money(v: i64) -> str` — `$1,234`, `-$1,234` as `Money.fmt`.

## Random (`random.blood`) - Java `java.util.Random` bit-for-bit
`Rng.new(seed: i64)`, `.next_f64()->f64`, `.next_float()->f32`, `.next_bool()->bool`,
`.next_int(bound: u64)->u64`. Per-tick draws allocate nothing.

## Day clock (`clock.blood`)
`tod(time)->i64`, `day(time)->i64`, `hour(tod)->u64`, `minute(tod)->u64`,
`clock(tod)->str`, `is_night(tod)`, `is_dusk(tod)`, `is_dawn(tod)`, `shop_open(tod)`,
`always_open(kind)`, `company_open(company_id, time_of_day, is_nation)`, `opens_at()->str`.

## Versioned save bytes (`bytes.blood`)
`SaveWriter.new(version: u16)` with `.u8 .bool .u16 .u32 .u64 .i64 .f64 .str .bytes .raw([u8]) .finish()->Vec<u8>`.
`SaveReader.new(move data: Vec<u8>, version: u16) fails { SaveError }` with the same
readers plus `.remaining()` and `.rest()->Vec<u8>`; `SaveError = Short | Version | Utf8`.

## Staggered schedule (`schedule.blood`)
`Schedule.new()`, `.add(period, offset)->u64`, `.due(now: i64)->u64` bitmask,
`.next(id)->i64`, `.period(id)->u64`. Up to 64 tasks; `due` allocates nothing.

## Java math (`java_math.blood`)
Exact ports of the JDK fdlibm routines behind `Math`: `sin`, `cos`, `tan`, `asin`, `acos`,
`atan`, `atan2`, `sqrt`, `hypot`, `pow`, `exp`, `log` (same operation order, integer bit
layout, special values, NaN propagation and rounding as Java with libm intrinsics off).
`sqrt` uses the hardware `std.f64.sqrt` (IEEE correctly rounded, bit-identical to the
fdlibm/Java oracle on every sample). `sin_cos(x)` shares one range reduction and returns the
exact `(sin, cos)` pair for movement ticks. `MthTable.new()` builds Minecraft's
65,536-entry float `Mth.SIN` table once with the same `(double)i * PI * 2.0 / 65536.0`
values; `.sin(f32)`, `.cos(f32)` do the same float multiply/add and `(int) & 0xffff` index
lookup, and `.sin_cos(f32)` shares the scaled index for both lookups. It also builds the
257-entry `ASIN_TAB`/`COS_TAB` tables used by the exact Minecraft `Mth.atan2` approximation
(`.atan2(y, x)`, verified bit for bit against 800 oracle samples in
`oracle/transport_traffic_atan2.tsv`). `MthTable.at(index)` exposes table entries for the
oracle. Oracle tests check 30,754 raw-bit f64 samples (`oracle/move_math.tsv`) and 105,590
raw-bit f32 table/lookup samples (`oracle/move_math_f32.tsv`) bit for bit, including fused
`sin_cos` pairs.
