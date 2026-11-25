import { beforeEach, describe, expect, it, vi } from 'vitest';
import { request, animalsApi } from '../../static/js/api.js';

describe('api.js', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('envía Bearer token y parsea JSON en respuestas 200', async () => {
    localStorage.setItem('agrostock_token', 'jwt-abc');
    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      })
    );

    const data = await request('/api/summary');
    expect(data).toEqual({ ok: true });
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/summary',
      expect.objectContaining({
        headers: expect.objectContaining({
          Authorization: 'Bearer jwt-abc',
          Accept: 'application/json'
        })
      })
    );
  });

  it('renueva el access token ante un 401 y reintenta la petición original', async () => {
    localStorage.setItem('agrostock_token', 'expired-token');

    const fetchMock = vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response(JSON.stringify({ message: 'Expired' }), {
        status: 401,
        headers: { 'content-type': 'application/json' }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ accessToken: 'new-token' }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      }))
      .mockResolvedValueOnce(new Response(JSON.stringify({ items: [] }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      }));

    const res = await animalsApi.getAll({ page: 0, size: 24 });
    expect(res).toEqual({ items: [] });
    expect(localStorage.getItem('agrostock_token')).toBe('new-token');
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(fetchMock).toHaveBeenNthCalledWith(1, '/api/animals?page=0&size=24', expect.any(Object));
    expect(fetchMock).toHaveBeenNthCalledWith(2, '/api/auth/refresh', expect.objectContaining({ method: 'POST' }));
  });
});
