# ic_market

Pure money-side rules on one `Market` struct. No drawing, no marrow calls.

## State (`Market`)
`t: Tables` (loaded once by `Tables.load()`, paths under `ic/data`), `p: PriceData`
(base/category/vanilla/metal/name/stack/durability for every priced item, registered
companies and supplier flags, resolved price-factor rules, contract pools/sections/gates,
reputation tiers, job outputs), plus dynamic sections:
- `acct`: players, balances, reputation, 20-line statements, known suppliers, inbox.
- `biz`: player companies, roles, shares, limits, logs, agreements/amendments and escrow, invites, pay-as, papers.
- `board`: contracts, bids, waiting lists, next id; `orders`: contract/manual robot orders.
- `stocks`: listed 16 company price history (20 days), holdings, awards.
- `shops`: shop counters, listings/stock, sales; `lic`: store and manufacturing licences.
- `news`: stories, seen marks; caches: top bid/day, saturation/day, rusty pool/day, schedule, seed, dust sold/day.

`Market.new(tables)`, `Market.save(writer)`, `Market.load(reader)` (`SAVE_VERSION = 1`,
one JSON field record in the versioned byte stream).

## Rules (method names on `Market`)
Prices: `markup`, `unit`, `buy_factor`, `top_bid`, `bids`, `sell_pay`, `cost_floor`,
`wear_factor`, `sat_mult/sat_batch/sat_record`, events via `starting_on/event_active`.
Accounts: `ensure_account`, `charge`, `deposit`, `pay`, `balance`, `withdraw`,
`deposit_notes`, `hire_guard`, `add_rep`.
Business: `draft_biz`, `sign_draft`, `amend_biz`, `cancel_draft`, `invite`,
`accept_invite`, `decline_invite`, `deposit_biz`, `withdraw_biz`, `biz_spend`, `leave_biz`,
`remove_member`, `set_role_biz`, `transfer_biz`, `close_biz`, `settings_biz`, `weekly_biz`,
`set_pay_as`.
Contracts: `fill_board`, `contract_bid`, `board_tick`, `contract_deliver`, `contract_load`,
`contract_ship_departed`, `contract_orbited`, `launch_delivers`, `order_bonus`, `ship_floor`,
`fill`, `tick` (staggered schedule).
Stocks: `stock_tick`, `stock_buy`, `stock_sell`, `stock_price`, `stock_history_at`.
Shops/other: `place_shop`, `shop_stock/price/take/buy/set_open/set_custom_name`, `shop_npc_tick`,
`stall_stocks`, `stall_floor`, `licence_price`, `buy_licence`,
`machine_allowed`, `freight_quote`, `print_price`, `news_post`, `news_seen`, `news_market_day`,
`nation_color`, `order_manual/order_pause/order_cancel/order_deliver/orders_sync`.

## Actions and views
`Action { screen, verb, a, b, text }` -> `Market.act(p, action, now) -> View`.
`View { ok, msg, rows: Vec<Row{key,label,a,b,c,d}> }`; views: `view_bank`, `view_catalogue`,
`view_quotes`, `view_contracts`, `view_business`, `view_shop`, `view_stocks`, `view_printing`,
`view_news`, `view_orders`, `view_freight`, `licence_rows`, `screen_view`.
Action text conventions: `"item|supplier"` for buy, `"item|company"` for sell, `"id|dock"` for load,
`"kind|nation"` for licence buy; `a,b` carry counts/bid/company/shop ids.

## Numbers and fixed bugs
All constants live in `ic/data/economy/rules.tsv` plus the economy/business/registry/ships
tables; news story colours use `nations.tsv` and `faction_nations.tsv` with `factions/nation_colors.tsv`.
Fixed: welcome statement uses the real day (bug 1), player/rival sealed-bid tie goes to the
rival (bug 2), job prices use the registry table (bug 5), buy-out clears stale share/limit
entries (business bug 5), and per-day caches live on `Market` (bug 9).

## Left out / approximations
- No screens, models, sounds, particles, store building, printing models, freight truck show.
- Supplier stock is unlimited (as in the original); shop counter stock/restock is modelled.
- Contract generation models quick, slot-group waits, tier bids, exports, ship floors and
  launch-only; delivery takes inventory count/used flag from the caller, so grade/FabMade/
  Pharma and ship transit checks need host inventory state.
- `cost_floor` runs the 0.95 shop floor and recipe closure from tables.
- Robot/worker planning, machine remote control and NPC pathing belong to `work`/`people`.
- Papers/certificates are stored as data (`Paper`, `BizState.papers`) for host items to render;
  news templates render market reports and events; other news generators take `NewsDraft`
  from their owning systems.
