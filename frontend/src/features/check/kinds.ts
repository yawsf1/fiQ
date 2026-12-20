export type Typed = 'TEXT' | 'URL' | 'PHONE' | 'RIB'

/** People paste whatever they have; fiQ works out what it is. The backend validates it again. */
export function detect(value: string): Typed {
  const v = value.trim()
  const compact = v.replace(/[\s.\-()]/g, '')
  if (/^(\+212|00212|0)[5-8]\d{8}$/.test(compact)) return 'PHONE'
  if (/^(MA\d{2})?\d{24}$/i.test(compact)) return 'RIB'
  if (/^(https?:\/\/)?([\w-]+\.)+[a-z\u0600-\u06ff]{2,}(:\d+)?([/?#]\S*)?$/i.test(v)) return 'URL'
  return 'TEXT'
}
/** While typing: digits only, but neither a phone number nor an account number yet. */
export function unfinished(value: string) {
  const digits = value.trim().replace(/[\s.\-()]/g, '')
  if (!/^(\+|MA)?\d{6,}$/i.test(digits)) return undefined
  return digits.length > 13 ? 'check.ribUnfinished' : 'check.phoneUnfinished'
}
export const CATEGORIES = [
  'BANK_IMPERSONATION',
  'DELIVERY',
  'GOVERNMENT',
  'JOB_OFFER',
  'INVESTMENT',
  'PRIZE',
  'CHARITY',
  'RELATIVE',
  'ACCOUNT_TAKEOVER',
  'OTHER',
] as const
export const REGIONS = [
  'TANGER_TETOUAN',
  'ORIENTAL',
  'FES_MEKNES',
  'RABAT_SALE_KENITRA',
  'BENI_MELLAL',
  'CASABLANCA_SETTAT',
  'MARRAKECH_SAFI',
  'DRAA_TAFILALET',
  'SOUSS_MASSA',
  'GUELMIM',
  'LAAYOUNE',
  'DAKHLA',
] as const
export const IMAGE_BYTES = 6 * 1024 * 1024
export const AUDIO_BYTES = 8 * 1024 * 1024
/** Synthetic examples used wherever the product demonstrates itself. Real message language, never translated. */
export const SAMPLES = [
  {
    id: 'parcel',
    text: 'AMANA : votre colis est bloqué en douane. Réglez 18,50 DH sous 24h pour éviter le retour : https://amana-suivi.top/colis',
  },
  { id: 'code', text: 'سلام خويا، صيفطت ليك واحد الكود بالغلط فالواتساب، عافاك صيفطو ليا دابا ضروري' },
  { id: 'mama', text: 'Mama ana bedelt numero, telephone tkhsser. 3afak sifti liya 1500 dh daba 3la had RIB, darori w matgouliha l7ed' },
  { id: 'normal', text: 'Salam, le plombier passe demain à 10h. Tu seras à la maison ?' },
] as const
