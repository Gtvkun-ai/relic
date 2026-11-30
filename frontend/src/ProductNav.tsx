import { useEffect, useRef, useState } from 'react'
import type { CatalogCollection } from './api-catalog'

type Props = {
  collections: CatalogCollection[]
  active: boolean
  page: string
}

export default function ProductNav({ collections, active, page }: Props) {
  const [mode, setMode] = useState<'closed' | 'hover' | 'expanded'>('closed')
  const root = useRef<HTMLDivElement>(null)
  const toggle = useRef<HTMLButtonElement>(null)
  const open = mode !== 'closed'

  useEffect(() => {
    if (!open) return
    function dismissOutside(event: PointerEvent) {
      if (event.target instanceof Node && !root.current?.contains(event.target)) setMode('closed')
    }
    function dismissOnEscape(event: KeyboardEvent) {
      if (event.key !== 'Escape') return
      if (root.current?.contains(document.activeElement)) toggle.current?.focus()
      setMode('closed')
    }
    document.addEventListener('pointerdown', dismissOutside)
    document.addEventListener('keydown', dismissOnEscape)
    return () => {
      document.removeEventListener('pointerdown', dismissOutside)
      document.removeEventListener('keydown', dismissOnEscape)
    }
  }, [open])

  return (
    <div
      className={`product-nav${active ? ' is-active' : ''}`}
      ref={root}
      onPointerEnter={event => {
        if (event.pointerType === 'mouse') setMode(previous => previous === 'closed' ? 'hover' : previous)
      }}
      onPointerLeave={event => {
        if (event.pointerType === 'mouse' && !root.current?.querySelector('ul :focus')) setMode('closed')
      }}
      onBlur={event => {
        if (!event.currentTarget.contains(event.relatedTarget)) setMode('closed')
      }}
    >
      <a href="#/catalog" className={active ? 'is-active' : undefined}
        aria-current={page === 'catalog' ? 'page' : undefined} onClick={() => setMode('closed')}>
        Sản phẩm
      </a>
      <button ref={toggle} type="button" className="product-nav-toggle"
        aria-label="Danh mục sản phẩm" aria-expanded={open} aria-controls="product-nav-categories"
        onClick={() => setMode(previous => previous === 'expanded' ? 'closed' : 'expanded')}>
        <span aria-hidden="true" />
      </button>
      <ul id="product-nav-categories" className="product-nav-list" hidden={!open}>
        {collections.map(({ slug, name }) => (
          <li key={slug}>
            <a href={`#/catalog/${slug}`} aria-current={page === `catalog/${slug}` ? 'page' : undefined}
              onClick={() => setMode('closed')}>{name}</a>
          </li>
        ))}
        {collections.length === 0 && <li><a href="#/collections" onClick={() => setMode('closed')}>Xem bộ sưu tập</a></li>}
      </ul>
    </div>
  )
}
