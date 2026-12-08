import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import ProductNav from '../ProductNav'
import type { CatalogCollection } from '../api-catalog'

const collections: CatalogCollection[] = [
  { slug: 'godzilla', name: 'Godzilla', description: null },
  { slug: 'ultraman', name: 'Ultraman', description: null },
]

describe('ProductNav', () => {
  it('renders category links by collection slug', () => {
    // The category <ul> starts collapsed (hidden attribute), so include hidden elements.
    render(<ProductNav collections={collections} active page="catalog" />)
    expect(screen.getByRole('link', { name: 'Godzilla', hidden: true })).toHaveAttribute('href', '#/catalog/godzilla')
    expect(screen.getByRole('link', { name: 'Ultraman', hidden: true })).toHaveAttribute('href', '#/catalog/ultraman')
  })

  it('renders the collections fallback link when there are no collections', () => {
    render(<ProductNav collections={[]} active={false} page="catalog" />)
    expect(screen.getByRole('link', { name: 'Xem bộ sưu tập', hidden: true })).toHaveAttribute('href', '#/collections')
  })
})
