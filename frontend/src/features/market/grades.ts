/*
  거래소 등급의 글자색. 등급 이름은 거래소가 준 그대로 쓰고, 색 값은 index.css의 --grade-*에 있다.

  이름까지 칠하지 않고 등급 글자에만 칠한다. 게임처럼 이름도 칠해 보니 줄마다 본문 색이 달라져 목록이 산만했다.
  모르는 등급이 오면 색을 지어내지 않고 보조 글자색으로 둔다. 틀린 등급처럼 보이는 것보다 낫다.
*/
const GRADE_TEXT: Record<string, string> = {
  일반: 'text-grade-normal',
  고급: 'text-grade-uncommon',
  희귀: 'text-grade-rare',
  영웅: 'text-grade-epic',
  전설: 'text-grade-legendary',
}

export function gradeTextClass(grade: string): string {
  return GRADE_TEXT[grade] ?? 'text-muted-foreground'
}
