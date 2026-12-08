export type CatalogCollection = {
  slug: string
  name: string
  description: string | null
}

export type CatalogProductImage = {
  id: string
  imageUrl: string
  sortOrder: number
  primary: boolean
}

export type CatalogProductAttribute = {
  id: string
  key: string
  value: string
  sortOrder: number
}

export type CatalogProduct = {
  id: string
  slug: string
  name: string
  description: string
  story?: string | null
  price: number
  currency: string
  status: string
  collection: CatalogCollection | null
  limitedEdition: boolean
  editionSize: number | null
  primaryImageUrl?: string | null
  images?: CatalogProductImage[]
  attributes?: CatalogProductAttribute[]
}

export type CatalogPage = {
  items: CatalogProduct[]
  page: number
  size: number
  totalItems: number
  totalPages: number
  first: boolean
  last: boolean
}

export function resolveMediaUrl(apiBaseUrl: string, url?: string | null): string | null {
  if (!url) return null
  if (/^https?:\/\//i.test(url) || url.startsWith('data:') || url.startsWith('blob:')) {
    return url
  }
  if (url.startsWith('/uploads/')) {
    const cleanBase = apiBaseUrl.replace(/\/+$/, '')
    return `${cleanBase}${url}`
  }
  return url
}

export async function fetchCatalog(apiBaseUrl: string, options?: { page: number; q: string; collection?: string; signal?: AbortSignal }): Promise<CatalogPage> {
  // Backend giới hạn kích thước một trang catalog ở 48 sản phẩm.
  const params = new URLSearchParams({size: options ? '12' : '48', sort: 'NEWEST', page: String(options?.page ?? 0)})
  if (options?.q.trim()) params.set('q', options.q.trim())
  if (options?.collection) params.set('collection', options.collection)
  const response = await fetch(apiBaseUrl + '/api/v1/products?' + params, { signal: options?.signal })

  if (!response.ok) {
    throw new Error('Catalog request failed with ' + response.status)
  }

  return (await response.json()) as CatalogPage
}
