import { readonly, ref } from 'vue';
import type { LocationQuery } from 'vue-router';

export function readCatalogLocation(query: LocationQuery) {
  const integer = (value: unknown, minimum: number) =>
    typeof value === 'string' && /^\d+$/.test(value) && Number.isSafeInteger(Number(value))
      && Number(value) >= minimum && Number(value) <= 2_147_483_647 ? Number(value) : undefined;
  return {
    keyword: typeof query.keyword === 'string' ? query.keyword.trim().slice(0, 100) : '',
    semesterId: integer(query.semesterId, 1),
    page: integer(query.page, 0) ?? 0,
  };
}

export function catalogQuery(state: ReturnType<typeof readCatalogLocation>) {
  return {
    keyword: state.keyword || undefined,
    semesterId: state.semesterId,
    page: state.page || undefined,
  };
}

const key = 'campus-enroll.catalog-view';
function storedQuery(): LocationQuery {
  try {
    const saved: unknown = JSON.parse(sessionStorage.getItem(key) ?? '{}');
    return saved && typeof saved === 'object' && !Array.isArray(saved) ? saved as LocationQuery : {};
  } catch {
    return {};
  }
}
const location = ref(readCatalogLocation(storedQuery()));
export const rememberedCatalog = readonly(location);

export function rememberCatalog(query: LocationQuery) {
  location.value = readCatalogLocation(query);
  try {
    sessionStorage.setItem(key, JSON.stringify(query));
  } catch {
    // The current tab still retains the catalog view in memory.
  }
}
