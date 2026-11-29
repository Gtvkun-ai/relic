declare module 'vietqr' {
  export class VietQR {
    constructor(options?: { clientID?: string; apiKey?: string })
    genQRCodeBase64(options: {
      bank: string
      accountName: string
      accountNumber: string
      amount: string
      memo: string
      template?: string
      media?: 'png' | 'jpg' | 'svg'
    }): Promise<{
      data: {
        code: string
        desc: string
        data?: {
          qrCode: string
          qrDataURL: string | null
        }
      }
    }>
  }
}
