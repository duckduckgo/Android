# Adding an icon

Ask the user for the icon name, then fetch it from the internal DDG Icons repository at
https://dub.duckduckgo.com/duckduckgo/Icons. An icon drawn or named without it won't match the design system.

- Keep the SVG file name as close to the original as possible, and import it as a vector asset
- An icon used by a single feature belongs in that feature's `-impl` module, not `common-ui`
- For theme colours, see Colors in `.claude/docs/android-design-system.md`
