# mc-plugin-seasoncycle

> [!WARNING]
> **AI-generated content.** This repository is comprised of AI-generated content, including its code,
> tests, documentation and configuration. Review it yourself before relying on it.

A Paper plugin that drives a recurring seasonal calendar per world (Spring,
Summer, Autumn, Winter) and lets the season affect climate, weather, snow and
ice, crops, and animal breeding.

## Features

- **Calendar**: configurable season lengths per world, with chat, title, or
  sound announcements and an optional section in WorldCore's
  shared sidebar. Follows the world clock, so
  sleeping counts, and keeps its place within the day across restarts.
  `SeasonTransitionEvent` fires on each change.
- **Climate**: every biome's own temperature, shifted by season. It changes over
  a few days, and drives snow, ice, crops, and breeding.
- **Weather**: winters are stormy and summers dry. Minecraft has one weather
  state per world, so this is world-wide. Weather set by commands or other
  plugins is left alone.
- **Winter**: storms lay drifts of varying depth, even in plains and forests, and
  players there see snow instead of rain. Lakes and rivers freeze from the edges.
- **Leaves**: deciduous trees thin in autumn, drop leaf litter, and regrow in
  spring.
- **Farming**: crops have temperature ranges and summer growth bonuses. Frost sets
  back exposed crops, and autumn harvests yield extra. A glass roof makes a
  greenhouse, and so does the tag `seasoncycle:greenhouse` on a WorldCore region
  (`/worldcore region tag <region> add seasoncycle:greenhouse`). Bone meal is not used up on a crop that cannot grow here now.
- **Wildlife**: breeding is best in spring, with a chance of an extra baby, and
  poor in the cold unless the animals have a roof.
- **Droughts and harsh winters**: droughts dry out open farmland; harsh winters
  bring deeper cold and longer storms.
- **Winter fishing**: extra fish and rare finds in the cold.

Only snow, ice, leaf litter, and leaves that SeasonCycle itself changed are ever
reverted, and only if the block is still as SeasonCycle left it. The records are
stored inside each chunk, so they always match the world, even after a crash or a
restored backup.

Setting `block-effects.enabled: false` undoes those changes in any season: loaded
chunks within seconds to minutes, others the next time they are loaded. Lost crop
growth and dried farmland recover by themselves, as in vanilla.

Seasons affect land that players claimed like any other. To keep them off a claim or another
build, give its WorldCore region or overlay the tag `seasoncycle:untouched`, with
`/wc region tag <region> add seasoncycle:untouched`.
SeasonCycle then adds no snow, ice, leaf litter, bare branches, frost damage or
dried farmland there, and undoes its earlier snow, ice, litter and lost leaves the
same way. Minecraft's own snow and ice still form where the biome is cold, and
crops still grow at the season's rate; `seasoncycle:greenhouse` changes that.

Other plugins read the season and temperature through WorldCore (see below) and
can listen for `SeasonTransitionEvent`. SeasonCycle has no other public API.

## Install

1. Build or download `SeasonCycle-<version>-<paper target>.jar`.
2. Put it in `plugins/`, next to WorldCore, and start the server.
3. Edit `plugins/SeasonCycle/config.yml`; every option is documented there.

## Commands and permissions

- `/seasoncycle status [world]` — show the current season and day, and when the next
  season starts. From the console without a world, shows every tracked world.
- `/seasoncycle climate [<world> <x> <z>]` — show temperature and precipitation.
  Only works where chunks are loaded.
- `/seasoncycle crops` — show how well each crop grows where you stand.
- `/seasoncycle setseason <world> <season> [day]` — jump to a season, or to a day
  within it (admin). For example, `setseason world winter 3` for full winter.
- `/seasoncycle reload` — reload `config.yml` (admin).

## WorldCore

WorldCore is required: without it the server refuses to load SeasonCycle, and if
WorldCore fails to start SeasonCycle disables itself. SeasonCycle shares:

- **World property** `seasoncycle:season`: the world's season, with the value
  `spring`, `summer`, `autumn` or `winter`. It is cleared for worlds SeasonCycle
  does not track (the Nether, the End and ignored worlds).
- **History event** `seasoncycle:season_changed` on the world, each time its
  season changes by a day advancing or by `/seasoncycle setseason`. The detail
  is the season it left and the one it entered, such as `winter -> spring`.
- **Location query** `worldcore:temperature`: the temperature at a block, including the season and any weather event. It is empty for untracked worlds,
  unloaded chunks and unknown worlds, where SeasonCycle does not answer.
- **Action bar** messages from bone meal and breeding, shown with the `normal`
  priority under `seasoncycle:<message>` (`bone_meal` or `breeding`).

A WorldCore failure is logged and does not stop a season change.

## Data and backups

Data lives in `plugins/SeasonCycle/data/seasoncycle.mv.db`. `/worldcore backup`
includes it while the server runs, and WorldCore's README says how to restore. Stop
the server before copying the file yourself.

## Known limitations

- Snow, ice and leaves do not change in the outermost loaded chunks until the
  chunks beside them load, so that they never cause new chunks to load or generate.
- Grass and leaf colours do not change; Minecraft ties them to the biome.
- Snowfall in temperate biomes is drawn for each player by hiding the rain, so
  the sky also looks clear to them.
- Weather that was already running when SeasonCycle was first installed, or that
  was set by a command or plugin, keeps its length. Seasonal timing starts with
  the next natural change.
- With the default `transition-days`, winter is not cold enough for snow in
  plains until its third day.

## Upgrading

An existing `config.yml` keeps working but also keeps its old values, such as a
winter too mild for snow in plains and weather events turned off. To get the new
defaults, move the file away, restart, and copy your own changes across.

Crops and wildlife follow the temperature only if your file has their
`temperature` settings. Earlier builds took missing ones from the defaults.

Mistakes in `config.yml` are now errors that name the setting: SeasonCycle will
not start with one, and `/seasoncycle reload` keeps the previous configuration.
Settings it does not recognise only give a warning.

`farming.greenhouses` is no longer used. Make the area a WorldCore overlay and give it
the tag `seasoncycle:greenhouse` instead.

`climate.region-size-chunks` and `leaf-drop.chance-per-run` are no longer used:
temperature is now read per block, and rates are per minute.

`ticks-per-day`, `block-effects.interval-ticks` and `block-effects.max-chunks-per-run` are
no longer used either. A day is one vanilla day; use the season lengths to change the pace.

A database made by a version with other tables is refused, and the plugin does not start. Use the
version that made it, or move the file away to start without data.

## Building

```
make test        # run the test suite
make build       # test and build a jar for the default Paper target
make build-all   # test and build a jar for every supported Paper target into dist/<target>/
make clean       # remove all build output
```

`make build-all` builds the targets in parallel; limit how many run at once with
`make build-all JOBS=2`. The supported Paper targets and their Java releases are
listed in the `PAPER_TARGETS` variable in the `Makefile`.

The build downloads `worldcore-api` and `worldcore-testing` 1.0.0-SNAPSHOT for each Paper
version from the Forgejo package registry set in `gradle.properties`. Reading it
needs no token.

`.forgejo/workflows/ci.yml` builds and tests every Paper version on each push to
`master`, pull request and `v*` tag. Pushes to `master` and pull requests that
change no source or Gradle files are skipped; the `paths` lists in the workflow
say which files count. As each one passes, a push to `master` publishes
snapshots of the installable jar as `dev.example:seasoncycle`, with versions
ending in `-26.1-SNAPSHOT` and so on. A tag such as `v1.0.0` publishes
`1.0.0-26.1` and so on, then creates a release without attached files.
Publishing needs the Actions secret `PACKAGES_TOKEN`: an access token with the
`write:package` scope.
