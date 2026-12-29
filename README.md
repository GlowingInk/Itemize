# Itemize
Java 25 Paper plugin and library for converting `String` data into typed objects through a keyed resolver registry.

## Overview

### Itemize (Paper Plugin)
Itemize runs on Paper 26.3+ servers, providing `/itemize` commands, built-in `ItemStack` and `Component` resolvers, and optional plugin integrations.

#### Commands
All action subcommands also have a silent `s`-prefixed variant (`sget`, `sgive`, `sdrop`, `sndrop`, `sfill`, `sput`, `ssave`, `ssend`, `sbroadcast`) that suppresses chat output.
Resolver `<value>` arguments tab-complete known keys for resolvers implementing `Resolver.WithKeys` (all built-in item resolvers do).
```text
/itemize item get vanilla diamond
/itemize item give @a group cool-item
/itemize item put world 0 64 0 0..8 group example-group
/itemize item save my-sword
```

- `/itemize help` - basic plugin info (`itemize.command`)
- `/itemize reload` - reload all chiefs and config files (`itemize.command.reload`)
- `/itemize item list` - list registered item resolvers (`itemize.command.item`)
- `/itemize item get <key> <value>` - resolve and give an item to yourself (`itemize.command.item.get`)
- `/itemize item give <player> <key> <value>` - resolve and give items to matching players (`itemize.command.item.give`)
- `/itemize item drop <world> <position> <key> <value>` - resolve and drop an item at a location (`itemize.command.item.drop`)
- `/itemize item ndrop <world> <position> <key> <value>` - resolve and drop an item naturally at a location (`itemize.command.item.ndrop`)
- `/itemize item fill <world> <position> <key> <value>` - fill every slot of a block inventory (`itemize.command.item.fill`)
- `/itemize item put <world> <position> <slots|add> <key> <value>` - place items into a slot range or add them to a block inventory (`itemize.command.item.put`)
- `/itemize item save <name>` - save the item in your main hand into `item-bukkit.yml` (`itemize.command.item.save`)
- `/itemize text list` - list registered text resolvers (`itemize.command.text`)
- `/itemize text send <player> <key> <value>` - resolve and send a message to matching players (`itemize.command.text.send`)
- `/itemize text broadcast <key> <value>` - resolve and broadcast a message (`itemize.command.text.broadcast`)

#### `itemize:vanilla`
Resolves vanilla materials, data components, and stack sizes via `<key>[components] [amount]`:
```text
diamond
minecraft:diamond_sword[custom_name='"Excalibur"'] 1
air
```
Non-item materials and non-positive amounts return `null`; air resolves to `ItemStack.empty()`.

#### `itemize:bukkit` (`item-bukkit.yml`)
Stores and resolves `ItemStack` entries serialized using Bukkit's `YamlConfiguration` format. Items can be saved directly in-game via `/itemize item save <name>` (supporting dot-separated sections) and immediately resolved via `itemize:bukkit <name>`.

#### `itemize:group` (`item-groups.yml`)
Defines named item redirects and weighted random item groups in a single file. An entry with `value` (and no `items`) acts as a redirect; an entry with non-empty `items` acts as a weighted random group with optional `air-weight` (chance to resolve to `null`) and per-item `weight` (defaults to `1`). Both forms support fixed or ranged `override-amount` (`min-max`) and `cache` (defaults to `false`; when `true`, resolves the target once on reload instead of on every call):
```yaml
cool-item:
  value: 'itemize:vanilla diamond'
  override-amount: '2'
  cache: true

example-group:
  air-weight: 5
  items:
    - value: 'itemize:vanilla dirt'
      override-amount: '1-10'
      weight: 8
    - value: 'itemize:group cool-item'
      override-amount: '2'
```
Forward references between entries are resolved automatically, and cyclic or invalid targets are skipped with a warning. Calling `resolvingSupplier("group", "example-group")` returns a supplier that rolls a fresh item on every `.get()` call.

#### `itemize:essentials`
Registered automatically when `Essentials` is enabled. Resolves items via EssentialsX's `ItemDb` and `MetaItemStack`:
```text
diamond
diamond 5
diamond_sword 1 sharpness:5 name:&aBlade
```
Inputs with a non-numeric second token or non-positive amount return `null`, matching Essentials `/item` syntax.

#### `itemize:executableitems`
Registered automatically when `ExecutableItems` is enabled. Resolves custom items via ExecutableItems' API (`<id> [amount] [usage]`):
```text
my_sword
my_sword 5
my_sword 1 10
```
Non-positive amounts, invalid usage values (below `-1`), extra tokens, or unknown item IDs return `null`.

### `itemize-api`
Core interfaces (`Itemize`, `ResolvingChief`, `Resolver`, `Resolver.WithKeys`, `KeyedType`, and `Itemize.Platform`) for registering and querying typed resolvers.

On Paper, the active `Itemize` instance is registered in Bukkit's `ServicesManager`.
```java
Itemize itemize = Bukkit.getServicesManager().load(Itemize.class);

itemize.whenReady(api -> {
    ResolvingChief<ItemStack> items = api.getChief(ItemStack.class);
    ItemStack sword = items.resolve("vanilla diamond_sword[enchantments={sharpness:5}] 1");
    Supplier<ItemStack> drop = items.resolvingSupplier("group", "example-group");
});
```
Custom resolvers can be registered during `onLoad` or `onEnable` before the initial `reload()` and readiness callbacks run:
```java
ResolvingChief<ItemStack> items = itemize.getChief(ItemStack.class);
items.addResolver(Key.key("myplugin", "custom"), params -> buildCustomItem(params));
```
Resolvers that can enumerate accepted parameter keys can additionally implement `Resolver.WithKeys` to provide suggestions in `/itemize` commands.

### `itemize-common`
Default thread-safe implementations and Adventure text resolvers built on top of `itemize-api`.

#### `SimpleItemize` & `SimpleResolvingChief`
`SimpleItemize` manages chiefs per `(Key, Class<?>)` and tracks readiness callbacks via `markReady()`.
`SimpleResolvingChief` supports lookups by full `Key` (`itemize:vanilla`) or short value alias (`vanilla`, first registered wins), reserves the `minecraft` namespace, and reloads resolvers in registration order.

#### `text`
`TextResolver`, `SimpleTextResolver`, and `CatchingTextResolver` wrap Adventure `ComponentDecoder<String, ? extends Component>` instances as `Resolver<Component>`.
The Paper plugin registers:
- `itemize:legacy` - `&` and `§` legacy formatting
- `itemize:inkymessage` - InkyMessage formatting
- `itemize:minimessage` - MiniMessage formatting (returns `null` on invalid syntax)

## Get it ![Version](https://img.shields.io/github/v/tag/GlowingInk/Itemize?sort=semver&style=flat&label=release)
Versions in dependency sections may be outdated. Check the badge above for the latest one.

Modules:
- `itemize-api` - core `Itemize`, `ResolvingChief`, `Resolver`, and `KeyedType` interfaces
- `itemize-common` - default `SimpleItemize`, `SimpleResolvingChief`, and text resolvers (pulls in `itemize-api`)
- `itemize-paper-item` - Paper `ItemResolver` implementations (pulls in `itemize-common`)

### Maven
Add to repositories
```xml
<repository>
    <id>glowing-ink</id>
    <url>https://repo.glowing.ink/releases</url>
    <!-- https://repo.glowing.ink/snapshots for snapshots -->
</repository>
```
Add to dependencies
```xml
<dependency>
    <groupId>ink.glowing.itemize</groupId>
    <artifactId>itemize-api</artifactId>
    <version>0.2.1</version>
    <scope>provided</scope>
</dependency>
```

### Gradle
```kotlin
repositories {
    maven {
        url = uri("https://repo.glowing.ink/releases")
        // https://repo.glowing.ink/snapshots for snapshots
    }
}

dependencies {
    compileOnly("ink.glowing.itemize:itemize-api:0.2.1")
}
```
