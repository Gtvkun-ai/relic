export type CatalogCollection = {
  slug: string
  name: string
  description: string | null
}

export type CatalogProduct = {
  id: string
  slug: string
  name: string
  description: string
  price: number
  currency: string
  status: string
  collection: CatalogCollection | null
  limitedEdition: boolean
  editionSize: number | null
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

export async function fetchCatalog(apiBaseUrl: string): Promise<CatalogPage> {
  // Backend giới hạn kích thước một trang catalog ở 48 sản phẩm.
  const response = await fetch(apiBaseUrl + '/api/v1/products?size=48&sort=NEWEST')

  if (!response.ok) {
    throw new Error('Catalog request failed with ' + response.status)
  }

  return (await response.json()) as CatalogPage
}
