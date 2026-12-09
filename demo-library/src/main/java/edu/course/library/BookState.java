package edu.course.library;

/** 状态模式：当前状态决定能否操作，以及成功后进入哪个状态。 */
public enum BookState {
    AVAILABLE {
        @Override
        BookState borrow() {
            return BORROWED;
        }
    },
    BORROWED {
        @Override
        BookState returnBook() {
            return AVAILABLE;
        }
    },
    MAINTENANCE;

    BookState borrow() {
        throw new IllegalStateException("当前状态不能借书：" + this);
    }

    BookState returnBook() {
        throw new IllegalStateException("当前状态不能还书：" + this);
    }
}
