// End-to-end tests (e2e/): against a running agent when E2E_URL is set (CI, job "e2e" in .github/workflows/build.yml),
// otherwise against the web demo, which only checks that the tests themselves work.
const { defineConfig } = require('@playwright/test');
const base = require('./playwright.config.js');

module.exports = defineConfig({
  ...base,
  testDir: require('path').join(__dirname, 'e2e'),
  testIgnore: [],
  workers: 1, // one agent, one settings file: the tests run in order
  use: { ...base.use, baseURL: process.env.E2E_URL || base.use.baseURL },
  webServer: process.env.E2E_URL ? undefined : base.webServer,
});
