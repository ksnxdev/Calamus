import ast

IMPORT_RULES = {
    "network": ("socket", "requests", "urllib", "httpx", "http.client", "aiohttp", "java.net", "urllib3"),
    "files": ("pathlib", "shutil", "tempfile", "zipfile", "java.io"),
    "device": ("subprocess", "android.provider", "android.telephony"),
    "messages": ("client_utils", "org.telegram.tgnet"),
    "app": ("hook_utils", "java.lang.reflect", "dalvik.system"),
}
CALL_RULES = {
    "code": {"eval", "exec", "compile", "__import__", "import_module", "InMemoryDexClassLoader",
             "DexClassLoader", "PathClassLoader", "loadLibrary", "loadClass", "CDLL", "PyDLL", "system", "Popen"},
    "files": {"open", "rmtree", "unlink", "remove", "makedirs", "read_bytes", "write_bytes"},
    "messages": {"send_message", "send_request", "edit_message", "delete_messages", "sendRequest",
                 "add_on_send_message_hook", "add_on_message_hook"},
    "app": {"getMethod", "getDeclaredMethod", "getClassLoader", "find_class", "hook_method", "hook_all_methods"},
}


def analyze(tree, requirements):
    findings = {}
    if requirements:
        findings["dependencies"] = 0

    def detect(category, line):
        findings.setdefault(category, line)

    def detect_symbol(name, line):
        for category, names in CALL_RULES.items():
            if name in names:
                detect(category, line)

    for node in ast.walk(tree):
        if isinstance(node, (ast.Import, ast.ImportFrom)):
            if isinstance(node, ast.ImportFrom):
                for alias in node.names:
                    detect_symbol(alias.name, node.lineno)
            modules = ([alias.name for alias in node.names] if isinstance(node, ast.Import)
                       else [node.module] if node.module else [])
            for category, prefixes in IMPORT_RULES.items():
                if any(module == prefix or module.startswith(prefix + ".") for module in modules for prefix in prefixes):
                    detect(category, node.lineno)
        elif isinstance(node, ast.Call):
            func = node.func
            name = func.id if isinstance(func, ast.Name) else func.attr if isinstance(func, ast.Attribute) else None
            if name is None:
                continue
            detect_symbol(name, node.lineno)
        elif isinstance(node, ast.Constant) and isinstance(node.value, str):
            if node.value.startswith("ZGV4Cj") and len(node.value) > 1024:
                detect("code", node.lineno)

    order = ("code", "network", "messages", "files", "device", "app", "dependencies")
    return [{"category": category, "line": findings[category]} for category in order if category in findings]
