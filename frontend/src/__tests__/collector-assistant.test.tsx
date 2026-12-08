import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { CollectorAssistantPanel } from '../CollectorAssistantPanel'

describe('CollectorAssistantPanel logged-out state', () => {
  it('shows the login invite and hides the concierge form when auth is null', () => {
    const { container } = render(<CollectorAssistantPanel auth={null} />)

    const loginLink = screen.getByRole('link', { name: /ĐĂNG NHẬP MỞ KHÓA/ })
    expect(loginLink).toHaveAttribute('href', '#/login')

    // The concierge form (preference textarea) must not render when logged out.
    expect(container.querySelector('#collector-preference')).toBeNull()
  })
})
