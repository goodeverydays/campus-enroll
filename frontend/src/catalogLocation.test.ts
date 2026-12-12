import { describe, expect, it } from 'vitest';
import { catalogQuery, readCatalogLocation, rememberCatalog, rememberedCatalog } from './catalogLocation';

describe('catalog location', () => {
  it('carries keyword, semester and page into a new navigation', () => {
    const query = { keyword: '数据库', semesterId: '7', page: '2' };
    rememberCatalog(query);
    expect(catalogQuery(rememberedCatalog.value)).toEqual({ keyword: '数据库', semesterId: 7, page: 2 });
  });

  it('rejects invalid and repeated query values', () => {
    expect(readCatalogLocation({ keyword: ['one', 'two'], semesterId: '0', page: '1e9' }))
      .toEqual({ keyword: '', semesterId: undefined, page: 0 });
    expect(readCatalogLocation({ page: '2147483648' }).page).toBe(0);
  });
});
