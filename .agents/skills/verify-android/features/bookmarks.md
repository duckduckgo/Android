# Bookmarks

The user saves pages, groups them in folders, sorts, reorders, edits, searches and deletes them, marks some as
favorites, and imports or exports them as an HTML file. This map describes how the screen behaves and how to
recognize each state, so that you can work out how to verify a change. It has no command recipes: `../SKILL.md`
covers driving the app.

## How to get to it (user POV)

- **Browser menu:** `bookmarksMenuItem`, on the New Tab Page and on a page. Tapping a bookmark closes the screen and loads it in the current tab.
- **Launcher shortcut:** long-press the app icon, then "Bookmarks". The same screen, but a tapped bookmark opens in a new tab.
- **Adding a page:** `addBookmarksMenuItem` in the browser menu saves the page at once and shows a sheet titled "Bookmark added in Bookmarks", with `setAsFavoriteSwitch` and `editBookmark`. The sheet closes by itself after about 3 seconds unless it is touched. The menu entry then reads "Edit Bookmark".
- **Favorites on the New Tab Page:** each favorite is a `quickAccessTitle`. A long press offers `edit`, `removeFromFavorites` and `delete`.

## The two toolbars

The `bookmarksSorting` flag picks the toolbar. Internal builds always force the flag on, whatever the Feature Flag
Inventory says, so the toolbar without sorting needs a test build with the flag forced off in code.

| | With sorting (internal builds) | Without sorting |
|---|---|---|
| Title | `toolbar_title` | text only, no id |
| Search | `searchMenu` | `action_search` |
| Add folder | `addFolderMenu` | `action_add_folder` |
| More options | `browserMenu`: `sortManually`, `sortByName`, `importBookmarks`, `exportBookmarks` | `desc:More options`, no id |

The layout holds both toolbars and hides one. When search opens, a search bar replaces the toolbar, with the same ids
in both versions: `upAction`, `omnibarTextInput` and `clearTextButton`.

## States and how to recognize them

Every state below is `BookmarksActivity`, except choosing a folder. The edit and add screens are dialogs on top of it, so `$V where` does not
tell them apart.

| State | What identifies it |
|---|---|
| Empty | `savedSiteEmptyHintTitle` "No bookmarks added yet", with `savedSiteEmptyHintDescription` and `savedSiteEmptyImportButton`. |
| List | Title "Bookmarks". Each row is an `item_container` with `primaryText` (the title), `secondaryText` (the site, or "1 item" or "Empty" for a folder) and `trailingIconContainer` (the row's menu). A favorite also has `favoriteStar`. |
| Folder | The same list, with the folder's name as the title. An open search hides that title. Each folder is a new `BookmarksActivity` on top of its parent. |
| Empty folder | The title and nothing under it. The empty message belongs to the main screen only. |
| Active search | `omnibarTextInput` is on screen and the toolbar title is not. |
| Search with no results | `savedSiteEmptyHint` "No results for '<query>'". This is a different id from the empty state's. |
| Sorted by name | Only the order shows it, and a tick in the menu. The tick is an image, so it needs a screenshot. |
| Reordering | The row being dragged shows a handle instead of its menu icon. |
| Pending delete | `snackbar_text` "Deleted <title>" and `snackbar_action` "Undo". The row is already gone from the list. |
| Row menu | `edit`, `addRemoveFavorite` (reads "Add to Favorites" or "Remove From Favorites") and `delete`. A folder has only `edit` and `delete`. With the brand design `radius` flag off (it is on by default), every row has the same id, `title`, so pick it by text: "Edit", "Add to Favorites" or "Remove From Favorites", and "Delete". |
| Edit or add | Title "Edit Bookmark", "Edit Folder" or "Add Folder", with `action_confirm_changes`, `savedSiteLocation`, and `action_delete` when editing. A bookmark also has `addToFavoritesSwitch`. |
| Choosing a folder | `BookmarkFoldersActivity`, title "Select Location". Tapping a folder returns to the edit screen. The move happens on `action_confirm_changes`. |
| Import dialog | `importButton` "Import From Google" and `selectFileButton` "Select Bookmarks File…". The code skips this dialog and opens the file picker when the import from Google is unavailable. |

## What should stay true

- **Search icon.** The main screen shows it from 5 items, counting folders but not what is inside them. A folder always shows it, even when empty.
- **Search scope.** Search covers every folder, wherever it was opened. It matches bookmark titles, URLs and folder names. Case doesn't matter in titles and folder names, but capital letters in a saved URL never match, even when typed exactly. An empty query lists everything.
- **Live results.** Editing or deleting a match updates an open search. Deleting one match leaves the others.
- **Recreating the screen.** Rotation, a font size change and the app being killed in the background keep an open search, its query and its results. With no search open, the same list or empty state comes back, never "No results for ''".
- **Closing search** brings back the folder it was opened from.
- **Empty state layout.** In landscape the icon, texts and button all fit on screen. With the largest font in landscape they don't fit, so the list starts at the icon and scrolls to the button.
- **Deleting.** The bookmark leaves the database only when the Undo message goes away. Undo brings it back. Leaving the screen or rotating ends the message, so the delete completes. Force-stopping the app while the message shows brings the bookmark back.
- **Deleting a folder** from its row menu asks first and says how many items are directly inside, although everything nested goes too. An empty folder goes straight to the Undo message.
- **Deleting from the edit screen** always asks first, also for a bookmark or an empty folder. A folder with items asks twice in a row, with the same text. Cancel on either dialog deletes nothing and also closes the edit screen.
- **Sorting.** One setting covers every folder and survives leaving the screen. By name ignores case and mixes folders with bookmarks. Going back to manual restores the user's own order.
- **Reordering.** A long press and drag works in manual order, also inside a folder, and is saved. During a search nothing moves. Sorted by name, a long press shows "Switch to manual sorting to rearrange bookmarks." and nothing moves.
- **Favorites.** Removing a favorite keeps the bookmark, also from the New Tab Page. Deleting a favorite from the New Tab Page deletes the bookmark too.
- **Folder choices.** When a folder is edited, "Select Location" leaves out that folder and the ones inside it.
- **Moving.** The item leaves its old folder and shows up in the new one.
- **Export** writes every folder, plus a "DuckDuckGo Favorites" folder when there are favorites, to `bookmarks_ddg_<date>.html`. Importing that file into an empty app restores the bookmarks, folders and stars.

## Gotchas

Test data:

- Importing an HTML file is the quickest way to get bookmarks and folders. An export from the app shows the format. The picker lists a file pushed to `/sdcard/Download` under Recent.
- Import never merges bookmarks, so importing a file twice duplicates them. It reuses any folder with the same name, even one inside another folder, so imported bookmarks can land there. The number in "Successfully imported 5 bookmarks" also counts new folders and favorites.

Reading the screen:

- `browserMenu` and `omnibarTextInput` are also ids in the browser. Check `$V where` before you rely on them.
- An empty `omnibarTextInput` reads "Search Bookmarks", which is its hint and not a query.
- The text fields in the edit and add screens are both `internal_edit_text`: the title is index 1 and the URL is index 2. `titleInput` and `urlInput` from the code never show up.
- `action_confirm_changes` is described as "Edit Bookmark" on every edit and add screen. `$V ui` lists it as clickable while it is disabled, and does the same for the sort and export entries of an empty list. Only a screenshot shows the grey.
- "More options for bookmark <title>" describes the site icon on the left, not the row's menu. The menu button has no description, so pick it by row order.
- An open menu hides the rest of the screen from `$V ui` and `$V text`.
- `savedSiteEmptyIcon` is not in `$V ui` or `$V text`, and `uiautomator dump` is killed while the android CLI server runs. Read positions from `adb shell dumpsys activity com.duckduckgo.savedsites.impl.bookmarks.BookmarksActivity`. It prints one block per open folder. With one folder open, the screen in front was the last block.

Behavior that looks like a mistake in your proof:

- The Undo message lasts a few seconds. Tap `snackbar_action` before you read the screen, or the delete completes first.
- Search results update 400 ms after the last key. Wait before you read them.
- With the keyboard open, the first Back closes the keyboard and the second closes the search.
- To check that a search survives the app being killed, send the app to the background and use `am kill`. `am force-stop` also drops the saved state, so the app reopens in the browser.
- Editing a search result, bookmark or folder, shows the folder where the search was opened as its location, not the one it is in. Saving any change moves it there. Develop has the same code, so don't blame the change you are verifying.
- The same thing can lose a folder. Open a folder, search for that same folder and rename it from the results: it becomes its own parent and disappears from the main list. Search still finds the bookmarks that were in it, but an export leaves them out.
- Changing the sorting inside a folder does not update the parent screen behind it. The parent shows the new order when it is opened again.
- On the toolbar without sorting, the search icon can stay hidden with a large list (seen with 1,503 bookmarks). The menu is built before the list loads and is not built again. The toolbar with sorting shows the icon with the same list.

## Driven and not driven

- **Driven with sorting:** everything above, on a Pixel 7 (API 37) and a Pixel 9 Pro emulator (API 36), except what the next two items list.
- **Driven without sorting:** the empty state, the list, search with a match inside a folder, rotation, and a search kept after the app was killed. Its More options menu was not opened, and sorting, editing, favorites and export were not tried there.
- **Not driven, so check before relying on it:**
  - The import from Google past Google's sign-in page. `importButton` opens `ImportGoogleBookmarksWebFlowActivity` on that page, and Back asks "Cancel import?".
  - The file picker opening directly when the import from Google is unavailable.
  - The Sync promotion above the list (`promotionContainer` in the code) and the "Download Missing Icons?" sheet.
  - Bookmarks that change through Sync.
  - The Bookmarks shortcut in the New Tab Page's shortcuts section.
  - Editing a URL, and adding a folder from "Select Location".
  - Split screen and Fire mode.
