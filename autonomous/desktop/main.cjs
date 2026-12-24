// Desktop shell: opens the built app from local files. No web server, no browser, no network needed.
const { app, BrowserWindow, Menu, session, shell } = require('electron');
const path = require('path');
const fs = require('fs');

const INDEX = path.join(__dirname, 'dist', 'index.html');

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  let win = null;

  app.on('second-instance', () => {
    if (!win) return;
    if (win.isMinimized()) win.restore();
    win.focus();
  });

  function createWindow() {
    Menu.setApplicationMenu(null);
    session.defaultSession.setPermissionRequestHandler((_wc, _permission, done) => done(false));

    win = new BrowserWindow({
      width: 1280,
      height: 820,
      minWidth: 420,
      minHeight: 600,
      show: false,
      title: 'TradeBrain Autonomous',
      backgroundColor: '#07111f',
      icon: path.join(__dirname, 'icon.png'),
      autoHideMenuBar: true,
      webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true, spellcheck: false }
    });

    win.once('ready-to-show', () => win.show());
    win.on('closed', () => { win = null; });

    // Links that leave the app open in the normal browser (https only); the app window never navigates away.
    win.webContents.setWindowOpenHandler(({ url }) => {
      if (/^https:\/\//i.test(url)) shell.openExternal(url);
      return { action: 'deny' };
    });
    win.webContents.on('will-navigate', (event, url) => {
      if (!url.startsWith('file://')) event.preventDefault();
    });

    if (!fs.existsSync(INDEX)) {
      win.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent('<body style="font:16px sans-serif;background:#07111f;color:#fff;padding:2rem"><h2>App files are missing</h2><p>Rebuild the app and try again.</p></body>'));
      return;
    }
    win.loadFile(INDEX);
  }

  app.whenReady().then(createWindow);
  app.on('window-all-closed', () => app.quit());
}
