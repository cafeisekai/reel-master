# Changelog

## Unreleased

### Saving and document handling
- Keep edits made during Save or Save as…, including when navigating away from a new document. Close only when the saved snapshot still matches the editable draft.
- Retain editor selection, destination and confirmation state across Activity recreation. Do not store the password typed in a dialog in saved Android state.
- Reject stale saves, conflicting writes to the same archive in one process, and overwrites that changed after confirmation. Preserve the draft on conflicts.
- Reject lossy encoding conversions. Handle BOM, LF/CRLF and limits in bytes; show a warning when interpreting otherwise unidentified invalid UTF-8 as ISO-8859-1.
- Show ordinary I/O errors for local files and external documents rather than requesting archive passwords. Offer a retry when a destination folder cannot be read.

### Search, navigation, and JSON
- Follow a moving selection and keep the caret visible when the viewport shrinks, without repeatedly restoring the old scroll position on focus.
- Search and replace across the whole document, with a size guard for large replacements. Sample scrollbar markers independently of the result list.
- Preserve number spelling, property order and duplicate keys during JSON formatting. Validate syntax and change only whitespace outside strings.
- Count Unicode code points and keep search controls usable in narrow layouts.

### Verification scope
- Standalone JVM and Python checks cover save lifecycle, codec, JSON, search, viewport, and workspace hygiene. See [the optional Compose/Robolectric suite](tests/ui/README.md) for synthetic editor and Activity tests.
- Activity recreation is not process-death recovery. Filesystems with unreliable modification timestamps and external writers cannot be covered by an in-process guard. Physical keyboards and storage providers need separate testing.
