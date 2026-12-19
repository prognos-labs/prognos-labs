import pathlib
MAIN = 'android-app/app/src/main/java/xyz/prognoslabs/app'
api = pathlib.Path(MAIN + '/data/TradingApi.kt')
s = api.read_text()
# Restore registerStatusFromJson, eaten by a wide regex.
if 'fun registerStatusFromJson' not in s:
    restore = '''/** Reads register_status: a registered flag or a plain status word. */
fun registerStatusFromJson(root: JsonObject?): RegisterStatus {
    val data = root?.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root ?: return RegisterStatus(false)
    val flag = jsonBoolean(data, "registered")
    if (flag != null) return RegisterStatus(flag)
    val status = (jsonString(data, "register_status") ?: jsonString(data, "status") ?: "").lowercase()
    return RegisterStatus(status == "registered")
}

'''
    marker = '/** Reads the setup message from register_message. */'
    assert marker in s
    s = s.replace(marker, restore + marker, 1)
s = s.replace('jsonNumber(root, "code")', 'root?.let { jsonNumber(it, "code") }')
api.write_text(s)
vm = pathlib.Path(MAIN + '/ui/AppViewModel.kt')
t = vm.read_text()
if 'import xyz.prognoslabs.app.model.basketMinimumTotalUsdt' not in t:
    anchor = 'import xyz.prognoslabs.app.model.basketFirstQuoteBlockIndex'
    if anchor in t:
        t = t.replace(anchor, anchor + '\nimport xyz.prognoslabs.app.model.basketMinimumTotalUsdt', 1)
    else:
        # Add after the last model import.
        lines = t.split('\n')
        idx = max(i for i, l in enumerate(lines) if l.startswith('import xyz.prognoslabs.app.model.'))
        lines.insert(idx + 1, 'import xyz.prognoslabs.app.model.basketMinimumTotalUsdt')
        t = '\n'.join(lines)
vm.write_text(t)
print('patch2 done')
