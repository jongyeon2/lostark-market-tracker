/** 아바타 부위. code는 거래소의 분류 번호다. */
export interface AvatarPart {
  code: string
  label: string
}

export const PARTS: readonly AvatarPart[] = [
  { code: '20005', label: '무기' },
  { code: '20010', label: '머리' },
  { code: '20020', label: '얼굴1' },
  { code: '20030', label: '얼굴2' },
  { code: '20050', label: '상의' },
  { code: '20060', label: '하의' },
  { code: '20070', label: '상하의 세트' },
  { code: '21400', label: '악기' },
  { code: '21500', label: '아바타 상자' },
  { code: '21600', label: '이동 효과' },
]
