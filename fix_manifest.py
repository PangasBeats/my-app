import pathlib, glob
# Find AndroidManifest.xml without typing the folder name
files = glob.glob("/sdcard/my-app/*/app/src/main/AndroidManifest.xml")
print("found:", files)
for f in files:
    t = pathlib.Path(f).read_text()
    perms = [
        '<uses-permission android:name="android.permission.BLUETOOTH" />',
        '<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />',
        '<uses-permission android:name="android.permission.BLUETOOTH_SCAN" />',
        '<uses-permission android:name="android.permission.BLUETOOTH_ADMIN" />',
    ]
    for p in perms:
        if "BLUETOOTH_CONNECT" in p and "BLUETOOTH_CONNECT" in t: continue
        if p not in t:
            # Insert before <application
            t = t.replace("<application", p + "\n    <application", 1)
            print("added:", p)
    pathlib.Path(f).write_text(t)
    print("saved", f)
print("done - now git add, commit, push")
