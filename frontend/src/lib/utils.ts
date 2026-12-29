import { clsx, type ClassValue } from 'clsx'
import { twMerge } from 'tailwind-merge'

// 모든 ui 블록이 쓰는 shadcn 클래스 병합 도우미.
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}




