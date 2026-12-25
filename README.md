# SkyGraph (Minecraft 26.3, Fabric)

Hold **Ctrl** while hovering a SkyBlock item in any inventory or menu.

## Build
1. Install JDK 25.
2. In this folder run `./gradlew build` (Windows: `gradlew.bat build`).
3. Copy `build/libs/skygraph-1.1.1.jar` into your `mods` folder. Needs Fabric Loader 0.20.1+.

## What the graph shows
- Ctrl + scroll switches 1D, 1W, 1M, 3M.
- Bazaar items: instant buy and instant sell.
- Auction items: average sale (blue) and lowest sale (green) per time bucket,
  plus the live lowest BIN as a number. SkyCofl's history is of sales, not of past BIN listings.
- Pets: filtered by rarity, up to 1M (the 3M history can't be filtered). Level is not filtered.
- Outliers: points below 60% or above 170% of the nearby median are hidden.
- Reforges, stars and enchants on gear are not filtered.
- Not supported: multi-enchant books, attribute shards.

Data: SkyCofl (https://sky.coflnet.com/data).
Check Hypixel's current mod rules before using; mods are used at your own risk.
