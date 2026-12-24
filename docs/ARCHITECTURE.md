# Architecture

```
Android Activity
  └── WebView (assets/index.html, app.js, styles.css)
        └── Android JavaScript interface
              └── Executor (off the UI thread)
                    └── Chaquopy Python module (api.py)
                          └── HTTPS requests to TGRCode API
```

The WebView loads bundled local assets. JavaScript is enabled for the app UI; file/content access is disabled. Network work runs on a worker thread. A request ID correlates each bridge response with its UI request.

The Python adapter uses only the standard library, avoiding the desktop application's PyWebView, PyYAML, and Requests dependencies on Android.

## API actions

- `listCourses`: Popular or Endless Challenge list by difficulty.
- `searchCourse`: course lookup by 9-character Course ID.
- `searchMaker`: maker lookup by 9-character Maker ID.
- `makerCourses`: courses uploaded by a maker.

## Storage

No storage permission is requested for online browsing. Future local-file features should start with Android's Storage Access Framework and operate only on user-selected locations.
