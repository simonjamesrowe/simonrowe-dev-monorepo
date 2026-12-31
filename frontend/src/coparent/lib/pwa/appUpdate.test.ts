import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

describe('watching for a new version', () => {
  let workers: EventTarget & { controller: unknown };

  beforeEach(() => {
    vi.resetModules();
    workers = Object.assign(new EventTarget(), { controller: null as unknown });
    Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: workers });
  });

  afterEach(() => {
    delete (navigator as { serviceWorker?: unknown }).serviceWorker;
  });

  const takesOver = () => workers.dispatchEvent(new Event('controllerchange'));

  it('does not count the first worker ever, which brings nothing newer', async () => {
    const { isUpdateReady, watchForUpdates } = await import('./appUpdate');
    watchForUpdates();
    takesOver();
    expect(isUpdateReady()).toBe(false);
    takesOver();
    expect(isUpdateReady()).toBe(true);
  });

  it('says so when a newer worker replaces the one in charge, and stops when told', async () => {
    workers.controller = {};
    const { isUpdateReady, subscribeUpdateReady, watchForUpdates } = await import('./appUpdate');
    const told = vi.fn();
    subscribeUpdateReady(told);
    watchForUpdates()();
    takesOver();
    expect(told).not.toHaveBeenCalled();
    watchForUpdates();
    takesOver();
    expect(isUpdateReady()).toBe(true);
    expect(told).toHaveBeenCalledOnce();
  });
});
