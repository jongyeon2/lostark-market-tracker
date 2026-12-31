import { StateIcon, type State } from './StateIcon'

export type Message = { icon: State; text: string }

/** 저장, 삭제의 결과 한 줄. 화면을 읽어 주는 프로그램이 바뀐 글을 읽도록, 글이 없을 때도 자리는 늘 둔다. */
export function StatusMessage({ message }: { message: Message | null }) {
  return (
    <p role="status" className="flex items-center gap-2 font-medium empty:my-0">
      {message !== null && (
        <>
          <StateIcon state={message.icon} />
          {message.text}
        </>
      )}
    </p>
  )
}
